package app.kotobapath.offline;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.HttpsURLConnection;

/** Official public-client ChatGPT plan usage; no app-wide key or embedded sign-in WebView. */
final class ChatGptClient {
    interface Events { void send(String name, String value); }
    interface ConversationReply { void completed(JSONObject message, String error); }
    private static final String AUTH = AuthProtocol.ISSUER + "/api/accounts/";
    private final Activity activity;
    private final Events events;
    private final PrivateStore storage;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final AtomicBoolean signingIn = new AtomicBoolean();
    private final AtomicBoolean generating = new AtomicBoolean();
    private volatile boolean closed;
    private volatile ServerSocket callbackServer;
    private JSONObject accounts;
    private final String hostId;

    ChatGptClient(Activity activity, Events events) {
        this.activity = activity; this.events = events; this.storage = new PrivateStore(activity);
        SharedPreferences preferences = activity.getSharedPreferences("chatgpt-host", 0);
        String existing = preferences.getString("host", null);
        hostId = existing == null ? "urn:uuid:" + UUID.randomUUID() : existing;
        if (existing == null) preferences.edit().putString("host", hostId).apply();
        try { accounts = storage.load(); }
        catch (Exception error) { accounts = new JSONObject(); }
    }
    private JSONArray profiles() throws Exception {
        if (accounts.optJSONArray("profiles") == null) accounts.put("profiles", new JSONArray());
        return accounts.getJSONArray("profiles");
    }
    private JSONObject active() throws Exception {
        String selected = accounts.optString("active"); JSONArray list = profiles();
        for (int i = 0; i < list.length(); i++) {
            JSONObject profile = list.getJSONObject(i);
            if (selected.equals(profile.optString("client_id"))) return profile;
        }
        return null;
    }
    private void message(String text) { events.send("kotoba-message", text); }
    private void ui(Runnable action) {
        activity.runOnUiThread(() -> { if (!closed && !activity.isFinishing() && !activity.isDestroyed()) action.run(); });
    }
    private static String label(JSONObject profile, int index) {
        return "연결 " + (index + 1) + " · " + profile.optString("email", "ChatGPT 계정");
    }
    void accountDialog() {
        work.execute(() -> {
            try {
                JSONArray list = profiles(); String[] choices = new String[list.length() + 3];
                for (int i = 0; i < list.length(); i++) {
                    JSONObject p = list.getJSONObject(i);
                    choices[i] = label(p, i) + (p.optString("client_id").equals(accounts.optString("active")) ? " (선택됨)" : "");
                }
                choices[list.length()] = "Continue with ChatGPT · 계정 추가";
                choices[list.length() + 1] = "ChatGPT 사용량·연결 권한 관리";
                choices[list.length() + 2] = "선택한 계정 연결 해제";
                ui(() -> new AlertDialog.Builder(activity).setTitle("내 ChatGPT 계정")
                    .setItems(choices, (dialog, which) -> {
                        if (which < list.length()) work.execute(() -> selectProfile(which));
                        else if (which == list.length()) startSignIn(null);
                        else if (which == list.length() + 1) openBrowser("https://chatgpt.com/settings/usage");
                        else work.execute(this::signOut);
                    }).setNegativeButton("닫기", null).show());
            } catch (Exception error) { message("ChatGPT 연결 목록을 읽지 못했습니다."); }
        });
    }
    private void selectProfile(int index) {
        try {
            JSONObject profile = profiles().getJSONObject(index);
            if (profile.optJSONObject("tokens") == null) { startSignIn(profile); return; }
            accounts.put("active", profile.getString("client_id")); storage.save(accounts);
            message("이 기기의 학습 기록은 유지하며 ChatGPT 계정을 선택했습니다.");
        } catch (Exception error) { message("계정을 선택하지 못했습니다."); }
    }
    private void openBrowser(String url) {
        ui(() -> {
            try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)); }
            catch (Exception error) { message("로그인할 브라우저를 열지 못했습니다."); }
        });
    }
    private void startSignIn(JSONObject previous) {
        if (!signingIn.compareAndSet(false, true)) { message("브라우저에서 진행 중인 로그인을 마쳐 주세요."); return; }
        ui(() -> new AlertDialog.Builder(activity).setTitle("Continue with ChatGPT")
            .setMessage("브라우저에서 본인 계정으로 로그인하고 ChatGPT 사용 권한을 승인합니다. 무료 계정 로그인만으로 GPT 사용량을 공유할 수는 없습니다. 기관 워크스페이스는 관리자 정책에 따라 외부 연결이 차단될 수 있습니다. 지원 계정이 없으면 Gemini API 또는 기본 학습을 이용하세요. 비밀번호는 앱에 입력하지 않으며 학습 기록은 유지됩니다.")
            .setPositiveButton("로그인 계속", (d, w) -> launchSignIn(previous))
            .setNegativeButton("취소", (d, w) -> signingIn.set(false))
            .setOnCancelListener(d -> signingIn.set(false)).show());
    }
    private void launchSignIn(JSONObject previous) {
        try { activity.startForegroundService(new Intent(activity, AuthKeepAliveService.class)); }
        catch (Exception error) { signingIn.set(false); message("로그인을 시작하지 못했습니다. 앱을 다시 열고 연결해 주세요."); return; }
        new Thread(() -> {
            boolean submitted = false;
            try (ServerSocket listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
                callbackServer = listener; listener.setSoTimeout(10 * 60 * 1000);
                String state = AuthProtocol.random(), nonce = AuthProtocol.random(), verifier = AuthProtocol.random();
                String redirect = "http://127.0.0.1:" + listener.getLocalPort() + "/auth/callback";
                String clientId = previous == null ? "dynamic_agent_client" : previous.getString("client_id");
                String url = AUTH + "authorize?client_id=" + Net.encode(clientId)
                    + "&response_type=code&redirect_uri=" + Net.encode(redirect)
                    + "&scope=" + Net.encode("openid profile email offline_access resource.invoke chatgpt.tokens.use.direct")
                    + "&resource=" + Net.encode(AuthProtocol.RESOURCE) + "&state=" + Net.encode(state)
                    + "&nonce=" + Net.encode(nonce) + "&code_challenge_method=S256&code_challenge=" + Net.encode(AuthProtocol.challenge(verifier))
                    + "&ext_agent_host_id=" + Net.encode(hostId);
                if (previous == null) url += "&agent_name_hint=" + Net.encode("Kotoba");
                openBrowser(url);
                long deadline = System.currentTimeMillis() + 10 * 60 * 1000;
                while (!closed && System.currentTimeMillis() < deadline) {
                    try (Socket socket = listener.accept()) {
                        socket.setSoTimeout(10000);
                        BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                        String request = boundedLine(reader);
                        String[] requestParts = request == null ? new String[0] : request.split(" ");
                        Uri callback = Uri.parse("http://127.0.0.1" + (requestParts.length < 2 ? "/" : requestParts[1]));
                        boolean valid = request != null && request.startsWith("GET /auth/callback?")
                            && "/auth/callback".equals(callback.getPath())
                            && AuthProtocol.equal(state, callback.getQueryParameter("state"));
                        byte[] response = ("HTTP/1.1 " + (valid ? "200 OK" : "400 Bad Request")
                            + "\r\nContent-Type: text/plain; charset=utf-8\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
                            + (valid ? "로그인 응답을 받았습니다. Kotoba 앱으로 돌아가세요." : "잘못된 로그인 응답입니다.")).getBytes(StandardCharsets.UTF_8);
                        socket.getOutputStream().write(response); socket.getOutputStream().flush();
                        if (!valid) continue;
                        if (callback.getQueryParameter("error") != null || callback.getQueryParameter("error_code") != null)
                            throw new SecurityException(AuthProtocol.loginFailure(callback.getQueryParameter("error_code") != null
                                ? callback.getQueryParameter("error_code") : callback.getQueryParameter("error")));
                        String issued = callback.getQueryParameter("client_id");
                        if (previous != null) {
                            if (issued != null && !clientId.equals(issued)) throw new SecurityException("연결 계정이 일치하지 않습니다.");
                            issued = clientId;
                        }
                        if (issued == null || !issued.matches("[A-Za-z0-9_-]{4,200}") || "dynamic_agent_client".equals(issued))
                            throw new SecurityException("앱 등록을 완료하지 못했습니다.");
                        String code = callback.getQueryParameter("code");
                        if (code == null || code.length() > 8192) throw new SecurityException("로그인 응답을 확인하지 못했습니다.");
                        String savedClient = issued;
                        work.execute(() -> completeSignIn(previous, savedClient, code, verifier, redirect, nonce));
                        submitted = true;
                        return;
                    }
                }
                throw new java.io.IOException("로그인 시간이 지났습니다. 다시 연결해 주세요.");
            } catch (Exception error) {
                signingIn.set(false);
                if (!closed) message(error instanceof SecurityException ? error.getMessage() : "로그인을 완료하지 못했습니다. 앱에서 다시 연결해 주세요.");
            } finally {
                callbackServer = null;
                if (!submitted) activity.stopService(new Intent(activity, AuthKeepAliveService.class));
            }
        }, "kotoba-sign-in").start();
    }
    private static String boundedLine(BufferedReader reader) throws Exception {
        StringBuilder line = new StringBuilder(); int c;
        while ((c = reader.read()) != -1 && c != '\n') {
            if (line.length() >= 16000) throw new java.io.IOException("Request too long");
            if (c != '\r') line.append((char) c);
        }
        return line.toString();
    }
    private void completeSignIn(JSONObject previous, String client, String code, String verifier, String redirect, String nonce) {
        try {
            // Retain a newly issued registration even if its one-time code has expired.
            JSONObject profile = previous == null ? new JSONObject().put("client_id", client) : previous;
            if (previous == null) { profiles().put(profile); storage.save(accounts); }
            JSONObject tokens = Net.json(AUTH + "oauth/token", null, "grant_type=authorization_code&client_id=" + Net.encode(client)
                + "&code=" + Net.encode(code) + "&code_verifier=" + Net.encode(verifier)
                + "&redirect_uri=" + Net.encode(redirect) + "&resource=" + Net.encode(AuthProtocol.RESOURCE), true);
            JSONObject jwks = Net.json(AuthProtocol.ISSUER + "/.well-known/jwks.json", null, null, false);
            JSONObject identity = AuthProtocol.verify(tokens.getString("id_token"), jwks, client, nonce, System.currentTimeMillis() / 1000);
            if (profile.has("subject") && !profile.getString("subject").equals(identity.getString("sub")))
                throw new SecurityException("이전에 연결한 계정과 다릅니다. 계정 추가로 연결해 주세요.");
            tokens.put("expires_at", System.currentTimeMillis() + tokens.getLong("expires_in") * 1000);
            profile.put("subject", identity.getString("sub")).put("email", identity.optString("email", "ChatGPT 계정"))
                .put("tokens", tokens).remove("model");
            accounts.put("active", client); storage.save(accounts);
            message(AuthProtocol.sharing(tokens) ? "내 ChatGPT 계정이 연결됐습니다. 앱 안에서 GPT 퀴즈를 만들 수 있습니다."
                : "로그인됐지만 GPT 사용 권한이 없습니다. 지원 요금제와 사용 권한을 확인하세요. 기본 학습은 계속 이용할 수 있습니다.");
        } catch (Exception error) { message(error instanceof SecurityException ? error.getMessage() : "로그인을 확인하지 못했습니다. 다시 연결해 주세요."); }
        finally { signingIn.set(false); activity.stopService(new Intent(activity, AuthKeepAliveService.class)); }
    }
    private JSONObject tokens(JSONObject profile) throws Exception {
        JSONObject tokens = profile.optJSONObject("tokens");
        if (tokens == null) throw new java.io.IOException("먼저 내 ChatGPT 계정으로 연결해 주세요.");
        if (tokens.optLong("expires_at") <= System.currentTimeMillis() + 60000) {
            String refresh = tokens.optString("refresh_token");
            if (refresh.isEmpty()) throw new java.io.IOException("ChatGPT 연결을 다시 로그인해 주세요.");
            JSONObject next = Net.json(AUTH + "oauth/token", null,
                "grant_type=refresh_token&client_id=" + Net.encode(profile.getString("client_id"))
                + "&refresh_token=" + Net.encode(refresh) + "&resource=" + Net.encode(AuthProtocol.RESOURCE), true);
            if (!next.has("refresh_token")) next.put("refresh_token", refresh);
            if (!next.has("scope")) next.put("scope", tokens.optString("scope"));
            next.put("expires_at", System.currentTimeMillis() + next.getLong("expires_in") * 1000);
            profile.put("tokens", next); storage.save(accounts); tokens = next;
        }
        if (!AuthProtocol.sharing(tokens)) throw new java.io.IOException("이 계정에서 ChatGPT 사용 권한이 승인되지 않았습니다. 기본 문제는 계속 이용할 수 있습니다.");
        return tokens;
    }
    void chooseModel() {
        work.execute(() -> {
            try {
                JSONObject profile = active(); if (profile == null) { accountDialog(); return; }
                JSONObject token = tokens(profile);
                JSONArray models = visibleModels(Net.json(AuthProtocol.RESOURCE + "/models", token.getString("access_token"), null, false));
                if (models.length() == 0) throw new java.io.IOException("이 계정에서 사용할 모델이 없습니다.");
                String[] names = new String[models.length()];
                for (int i = 0; i < names.length; i++) names[i] = models.getJSONObject(i).getString("display_name");
                ui(() -> new AlertDialog.Builder(activity).setTitle("ChatGPT 모델 · 퀴즈와 회화")
                    .setItems(names, (d, index) -> work.execute(() -> {
                        try { profile.put("model", models.getJSONObject(index).getString("slug")); storage.save(accounts); message("퀴즈와 회화에 사용할 모델을 선택했습니다."); }
                        catch (Exception error) { message("모델을 저장하지 못했습니다."); }
                    })).setNegativeButton("닫기", null).show());
            } catch (Exception error) { message(error.getMessage()); }
        });
    }
    private static JSONArray visibleModels(JSONObject value) throws Exception {
        JSONArray models = value.getJSONArray("models"), visible = new JSONArray();
        for (int i = 0; i < models.length(); i++) {
            JSONObject model = models.getJSONObject(i);
            if ("list".equals(model.optString("visibility")) && !model.optString("slug").isEmpty()) visible.put(model);
        }
        return visible;
    }
    void converse(JSONObject session, ConversationReply callback) {
        final JSONObject request;
        try { request = ConversationState.request(session); }
        catch (Exception error) { ui(() -> callback.completed(null, error.getMessage())); return; }
        if (!generating.compareAndSet(false, true)) {
            ui(() -> callback.completed(null, "다른 GPT 요청을 처리 중입니다. 완료된 뒤 다시 시도해 주세요.")); return;
        }
        work.execute(() -> {
            JSONObject result = null; String failure = null;
            try {
                JSONObject profile = active();
                if (profile == null) throw new java.io.IOException("상단의 계정·설정에서 내 ChatGPT 계정을 먼저 연결해 주세요.");
                String bearer = tokens(profile).getString("access_token");
                JSONArray models = visibleModels(Net.json(AuthProtocol.RESOURCE + "/models", bearer, null, false));
                if (models.length() == 0) throw new java.io.IOException("이 계정에서 사용할 모델이 없습니다.");
                String model = models.getJSONObject(0).getString("slug"), selected = profile.optString("model");
                for (int i = 0; i < models.length(); i++) if (selected.equals(models.getJSONObject(i).getString("slug"))) model = selected;
                result = ConversationState.assistant(response(bearer, request.put("model", model)));
            } catch (Exception error) {
                // HTTP errors are curated by Net/response; never surface raw response bodies or tokens.
                failure = error instanceof java.io.IOException || error instanceof IllegalArgumentException
                    ? error.getMessage() : "회화 응답을 받지 못했습니다. 연결을 확인하고 다시 시도해 주세요.";
            } finally { generating.set(false); }
            JSONObject reply = result; String error = failure;
            ui(() -> callback.completed(reply, error));
        });
    }
    void generate(String lessonText) {
        if (lessonText == null || lessonText.length() > 20000) return;
        if (!generating.compareAndSet(false, true)) { message("GPT 문제를 생성 중입니다. 잠시 기다려 주세요."); return; }
        work.execute(() -> {
            try {
                JSONObject lesson = new JSONObject(lessonText), profile = active();
                if (profile == null) throw new java.io.IOException("설정에서 내 ChatGPT 계정을 먼저 연결해 주세요.");
                JSONObject token = tokens(profile); String bearer = token.getString("access_token");
                JSONArray models = visibleModels(Net.json(AuthProtocol.RESOURCE + "/models", bearer, null, false));
                if (models.length() == 0) throw new java.io.IOException("이 계정에서 사용할 GPT 모델이 없습니다.");
                String model = models.getJSONObject(0).getString("slug"), selected = profile.optString("model");
                for (int i = 0; i < models.length(); i++) if (selected.equals(models.getJSONObject(i).getString("slug"))) model = selected;
                JSONObject body = new JSONObject().put("model", model).put("store", false).put("stream", true)
                    .put("instructions", "You create accurate Japanese practice for Korean learners. Return ONLY valid JSON: {\"questions\":[{\"type\":\"choice\",\"prompt\":\"...\",\"options\":[\"...\",\"...\",\"...\",\"...\"],\"answer\":\"exact option\",\"explanation\":\"Korean explanation\"}]}. Create exactly 10 distinct questions on the supplied lesson and level, with exactly one defensible answer each. Use natural Japanese. No markdown, no tools. Keep each explanation concise. Do not request account data.")
                    .put("input", new JSONArray().put(new JSONObject().put("role", "user").put("content", lesson.toString())));
                String output = response(bearer, body);
                JSONObject result = new JSONObject().put("lessonId", lesson.getString("id")).put("text", output);
                events.send("kotoba-ai-quiz", result.toString());
            } catch (Exception error) {
                try { events.send("kotoba-ai-quiz", new JSONObject().put("error", error.getMessage() == null ? "GPT 문제를 만들지 못했습니다." : error.getMessage()).toString()); }
                catch (Exception ignored) { /* no credentials in errors */ }
            } finally { generating.set(false); }
        });
    }
    private static String response(String bearer, JSONObject body) throws Exception {
        HttpsURLConnection connection = Net.connect(AuthProtocol.RESOURCE + "/responses", bearer);
        try {
            connection.setRequestMethod("POST"); connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json"); connection.setRequestProperty("Accept", "text/event-stream");
            try (java.io.OutputStream out = connection.getOutputStream()) { out.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            int status = connection.getResponseCode();
            if (status != 200) throw new java.io.IOException(status == 429
                ? "ChatGPT 사용 한도에 도달했습니다. 기본 문제로 계속 학습하세요."
                : "GPT 요청을 완료하지 못했습니다 (" + status + "). 계정 연결과 사용 권한을 확인하세요.");
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                return ResponseStream.read(reader);
            }
        } finally { connection.disconnect(); }
    }
    private void signOut() {
        try {
            JSONObject profile = active(); if (profile == null) { message("연결된 ChatGPT 계정이 없습니다."); return; }
            JSONObject token = profile.optJSONObject("tokens"); boolean revoked = true;
            if (token != null && !token.optString("refresh_token").isEmpty()) {
                try {
                    Net.json(AUTH + "oauth/revoke", null, "token=" + Net.encode(token.getString("refresh_token"))
                        + "&token_type_hint=refresh_token&client_id=" + Net.encode(profile.getString("client_id")), true);
                } catch (Exception error) { revoked = false; }
            }
            profile.remove("tokens"); profile.remove("model"); storage.save(accounts);
            message(revoked ? "ChatGPT 연결을 해제했습니다. 학습 기록은 유지됩니다."
                : "기기에서 로그아웃했습니다. 원격 연결 해제를 확인하지 못했으니 ChatGPT 설정에서도 권한을 해제하세요.");
        } catch (Exception error) { message("연결 해제를 완료하지 못했습니다."); }
    }
    void close() {
        closed = true; work.shutdown();
        activity.stopService(new Intent(activity, AuthKeepAliveService.class));
        ServerSocket listener = callbackServer;
        if (listener != null) try { listener.close(); } catch (Exception ignored) { }
    }
}
