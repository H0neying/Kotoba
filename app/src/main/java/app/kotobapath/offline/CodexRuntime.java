package app.kotobapath.offline;

import android.content.Context;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import javax.net.ssl.*;

/** Private stdio transport to official Codex 0.170.0; no TCP app-server or shared host auth. */
final class CodexRuntime implements AutoCloseable {
    interface Refresh { JSONObject tokens(JSONObject params) throws Exception; }
    final File home;
    final File workspace;
    private final Process process;
    private final CodexProxy proxy;
    private final BufferedWriter writer;
    private final Map<Long, CompletableFuture<JSONObject>> pending = new ConcurrentHashMap<>();
    private final AtomicLong sequence = new AtomicLong();
    private final ExecutorService refreshes = Executors.newSingleThreadExecutor();
    final CompletableFuture<JSONObject> login = new CompletableFuture<>();
    private final CompletableFuture<String> answer = new CompletableFuture<>();
    private volatile String finalText = "";
    private volatile boolean closed;
    CodexRuntime(Context context, boolean signingIn, Refresh refresh) throws Exception {
        File root = new File(context.getNoBackupFilesDir(), "codex-runtime");
        home = new File(root, "run-" + UUID.randomUUID()); workspace = new File(home, "workspace");
        if (!workspace.mkdirs()) throw new IOException("AI 연습 공간을 준비하지 못했습니다.");
        File binary = new File(context.getApplicationInfo().nativeLibraryDir, "libcodex.so");
        if (!binary.isFile()) { erase(home); throw new IOException("이 기기용 ChatGPT 실행 모듈이 없습니다. 64비트 Android용 최신 APK를 설치하세요."); }
        Files.write(new File(home, "config.toml").toPath(), config(signingIn).getBytes(StandardCharsets.UTF_8));
        File certificates = new File(home, "ca.pem"); certificates(certificates);
        proxy = new CodexProxy();
        Process started;
        try {
            ProcessBuilder builder = new ProcessBuilder(binary.getAbsolutePath(), "--listen", "stdio://"); builder.directory(workspace);
            Map<String,String> env = builder.environment();
            // Allow no desktop credentials, user configuration or inherited proxy injection.
            env.clear(); env.put("PATH", "/system/bin"); env.put("SHELL", "/system/bin/sh");
            env.put("HOME", home.getAbsolutePath()); env.put("CODEX_HOME", home.getAbsolutePath()); env.put("TMPDIR", context.getCacheDir().getAbsolutePath());
            env.put("SSL_CERT_FILE", certificates.getAbsolutePath()); env.put("NO_COLOR", "1");
            for (String name : new String[]{"HTTPS_PROXY", "HTTP_PROXY", "https_proxy", "http_proxy", "ALL_PROXY"}) env.put(name, proxy.url());
            env.put("NO_PROXY", "localhost,127.0.0.1"); env.put("no_proxy", "localhost,127.0.0.1");
            started = builder.start();
        } catch (Exception e) { proxy.close(); erase(home); throw new IOException("ChatGPT 실행 모듈을 시작하지 못했습니다. 최신 APK와 기기 저장 공간을 확인하세요."); }
        process = started; writer = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        Thread errors = new Thread(() -> { try (InputStream in = process.getErrorStream()) { byte[] discard = new byte[4096]; while (in.read(discard) != -1) { } } catch (IOException ignored) { } }, "codex-stderr-discard"); errors.setDaemon(true); errors.start();
        Thread reader = new Thread(() -> {
            try (BufferedReader input = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line; while ((line = boundedLine(input)) != null) receive(new JSONObject(line), refresh);
            } catch (Exception ignored) { /* Never surface raw process output. */ }
            finally { IOException e = new IOException("ChatGPT 실행 연결이 닫혔습니다. 다시 시도하세요."); fail(e); }
        }, "codex-rpc"); reader.setDaemon(true); reader.start();
        try {
            request("initialize", new JSONObject().put("clientInfo", new JSONObject().put("name", "kotoba_android").put("title", "Kotoba").put("version", BuildConfig.VERSION_NAME))
                .put("capabilities", new JSONObject().put("experimentalApi", true)), 45);
            send(new JSONObject().put("method", "initialized"));
        } catch (Exception e) { close(); throw e; }
    }
    static String config(boolean login) {
        return "cli_auth_credentials_store = \"" + (login ? "file" : "ephemeral") + "\"\n"
            + "approval_policy = \"never\"\nsandbox_mode = \"read-only\"\nweb_search = \"disabled\"\n"
            + "[analytics]\nenabled = false\n[feedback]\nenabled = false\n"
            + "[features]\nshell_tool = false\nunified_exec = false\napply_patch_freeform = false\nview_image = false\n"
            + "browser_use = false\ncomputer_use = false\napps = false\nconnectors = false\nplugins = false\n"
            + "memories = false\nmemory_tool = false\nmulti_agent = false\ncollab = false\njs_repl = false\n"
            + "workspace_dependencies = false\nskill_search = false\nhooks = false\ncodex_hooks = false\n"
            + "[mcp_servers]\n";
    }
    private static void certificates(File file) throws Exception {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()); factory.init((KeyStore)null);
        StringBuilder pem = new StringBuilder();
        for (TrustManager manager : factory.getTrustManagers()) if (manager instanceof X509TrustManager) {
            for (X509Certificate cert : ((X509TrustManager)manager).getAcceptedIssuers()) pem.append("-----BEGIN CERTIFICATE-----\n")
                .append(Base64.getMimeEncoder(64, new byte[]{10}).encodeToString(cert.getEncoded())).append("\n-----END CERTIFICATE-----\n");
        }
        if (pem.length() == 0) throw new IOException("기기의 보안 인증서를 확인하지 못했습니다.");
        Files.write(file.toPath(), pem.toString().getBytes(StandardCharsets.US_ASCII));
    }
    private static String boundedLine(BufferedReader input) throws IOException {
        StringBuilder text = new StringBuilder(); int c;
        while ((c = input.read()) != -1) { if (c == '\n') return text.toString(); if (text.length() > 4 * 1024 * 1024) throw new IOException(); text.append((char)c); }
        return text.length() == 0 ? null : text.toString();
    }
    private synchronized void send(JSONObject message) throws IOException { if (closed) throw new IOException("연결이 닫혔습니다."); writer.write(message.toString()); writer.newLine(); writer.flush(); }
    JSONObject request(String method, JSONObject params, int seconds) throws Exception {
        long id = sequence.incrementAndGet(); CompletableFuture<JSONObject> future = new CompletableFuture<>(); pending.put(id, future);
        try {
            send(new JSONObject().put("id", id).put("method", method).put("params", params));
            JSONObject response = future.get(seconds, TimeUnit.SECONDS);
            if (response.has("error")) throw new IOException(CodexProtocol.failure(response.getJSONObject("error").optString("message")));
            return response.getJSONObject("result");
        } catch (TimeoutException e) { throw new IOException("ChatGPT 응답 시간이 초과됐습니다. 다시 시도하세요."); }
        finally { pending.remove(id); }
    }
    private void receive(JSONObject message, Refresh refresh) throws Exception {
        String method = message.optString("method"); JSONObject params = message.optJSONObject("params");
        if (message.has("id") && !method.isEmpty()) {
            Object id = message.get("id");
            if (method.equals("account/chatgptAuthTokens/refresh") && refresh != null) {
                refreshes.execute(() -> { try { send(new JSONObject().put("id", id).put("result", refresh.tokens(params))); }
                    catch (Exception e) { try { send(new JSONObject().put("id", id).put("error", new JSONObject().put("code", -32001).put("message", "Sign in again"))); } catch (Exception ignored) { } } });
            } else send(new JSONObject().put("id", id).put("error", new JSONObject().put("code", -32601).put("message", "Tools and approvals are unavailable in Kotoba")));
        } else if (method.isEmpty() && message.has("id")) {
            CompletableFuture<JSONObject> future = pending.get(message.optLong("id")); if (future != null) future.complete(message);
        } else if (params != null) {
            if (method.equals("account/login/completed")) login.complete(params);
            else if (method.equals("item/completed")) {
                JSONObject item = params.optJSONObject("item");
                if (item != null && "agentMessage".equals(item.optString("type"))) finalText = item.optString("text");
            } else if (method.equals("turn/completed")) {
                JSONObject turn = params.getJSONObject("turn");
                if ("completed".equals(turn.optString("status")) && !finalText.isEmpty()) answer.complete(finalText);
                else answer.completeExceptionally(new IOException(CodexProtocol.failure(turn.optJSONObject("error") == null ? "" : turn.getJSONObject("error").optString("message"))));
            }
        }
    }
    String generate(String instructions, String prompt, String model, JSONObject schema) throws Exception {
        JSONObject start = request("thread/start", CodexProtocol.thread(workspace.getAbsolutePath(), instructions, model), 60);
        JSONObject turn = new JSONObject().put("threadId", start.getJSONObject("thread").getString("id"))
            .put("input", new JSONArray().put(new JSONObject().put("type", "text").put("text", prompt)));
        if (schema != null) turn.put("outputSchema", schema);
        request("turn/start", turn, 60);
        try { return answer.get(150, TimeUnit.SECONDS); }
        catch (ExecutionException e) { throw new IOException(e.getCause().getMessage()); }
        catch (TimeoutException e) { throw new IOException("ChatGPT 응답 시간이 초과됐습니다. 작성한 답변은 유지됩니다."); }
    }
    private void fail(Exception e) { for (CompletableFuture<JSONObject> f : pending.values()) f.completeExceptionally(e); login.completeExceptionally(e); answer.completeExceptionally(e); }
    @Override public synchronized void close() {
        if (closed) return; closed = true; process.destroy(); proxy.close(); refreshes.shutdownNow(); fail(new IOException("요청이 취소됐습니다."));
        try { if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        erase(home);
    }
    static void erase(File directory) {
        // Only callers' per-run, non-backup runtime directories; never the learning database.
        File[] children = directory.listFiles(); if (children != null) for (File child : children) {
            if (child.isDirectory() && !Files.isSymbolicLink(child.toPath())) erase(child); else child.delete();
        }
        directory.delete();
    }
}
