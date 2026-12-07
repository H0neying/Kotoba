package app.kotobapath.offline;

import android.app.*;
import android.content.Intent;
import android.net.Uri;
import android.view.WindowManager;
import android.widget.TextView;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Own-account Codex OAuth; never imports desktop or browser credentials. */
final class ChatGptClient {
    interface Events { void send(String name, String value); }
    interface ConversationReply { void completed(JSONObject message, String error); }
    private final Activity activity;
    private final Events events;
    private final PrivateStore storage;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile boolean closed;
    private volatile CodexRuntime running;
    private volatile String model;
    ChatGptClient(Activity activity, Events events) {
        this.activity = activity; this.events = events;
        storage = new PrivateStore(activity, "codex-accounts", ".codex.accounts");
        model = activity.getPreferences(0).getString("codex-model", "");
        work.execute(() -> CodexRuntime.erase(new File(activity.getNoBackupFilesDir(), "codex-runtime")));
    }
    private void ui(Runnable action) { activity.runOnUiThread(() -> { if (!closed && !activity.isDestroyed() && !activity.isFinishing()) action.run(); }); }
    private void message(String value) { if (!closed) events.send("kotoba-message", value); }
    void accountDialog() {
        if (busy.get()) { message("진행 중인 ChatGPT 요청을 마친 뒤 계정을 변경하세요."); return; }
        work.execute(() -> {
            String status;
            try { JSONObject t = storage.load(); status = t.has("access_token") ? "연결됨 · " + t.optString("plan", "ChatGPT") : "새 ChatGPT 로그인이 필요합니다."; }
            catch (Exception e) { status = "저장된 연결을 읽지 못했습니다. 다시 로그인하세요."; }
            String detail = status;
            ui(() -> new AlertDialog.Builder(activity).setTitle("ChatGPT 로그인 · Codex")
                .setItems(new String[]{detail, "브라우저로 ChatGPT 로그인", "기기 코드로 로그인 · 브라우저 연결이 안 될 때", "ChatGPT 사용량 확인", "휴대폰에서 로그아웃"}, (d, which) -> {
                    if (which == 1 || which == 2) confirmLogin(which == 2);
                    else if (which == 3) open("https://chatgpt.com/codex/settings/usage");
                    else if (which == 4) logout();
                }).setNegativeButton("닫기", null).show());
        });
    }
    private void confirmLogin(boolean device) {
        new AlertDialog.Builder(activity).setTitle("내 ChatGPT로 회화 연습")
            .setMessage("OpenAI 공식 브라우저 로그인으로 이 휴대폰의 Codex를 연결합니다. API 키는 필요하지 않습니다. 비밀번호는 브라우저에서만 입력하세요.\n\n계정·워크스페이스의 Codex 사용 권한과 한도가 적용됩니다. 무료 계정 지원 여부는 OpenAI의 현재 제공 범위에 따라 달라집니다. 기관 정책을 우회하지 않습니다. 이전 앱에서 연결한 계정도 새 로그인이 필요합니다.\n\n회화 전송 시 해당 연습의 대화와 규칙을 OpenAI로 보냅니다. 토큰은 암호화하여 휴대폰에 보관하고 학습 백업에서 제외합니다.")
            .setPositiveButton("로그인", (d,w) -> signIn(device)).setNegativeButton("취소", null).show();
    }
    private void open(String address) {
        ui(() -> { try {
            Uri url = Uri.parse(address);
            if (!"https".equals(url.getScheme()) || !("auth.openai.com".equals(url.getHost()) || "chatgpt.com".equals(url.getHost())) || url.getUserInfo() != null || url.getPort() != -1) throw new IOException();
            activity.startActivity(new Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (Exception e) { message("브라우저를 열지 못했습니다. 기본 브라우저를 설정하고 다시 시도하세요."); } });
    }
    private CodexRuntime runtime(boolean login) throws Exception {
        if (closed) throw new IOException("앱이 종료됐습니다.");
        CodexRuntime result = new CodexRuntime(activity, login, params -> {
            JSONObject token = tokens(true);
            if (params != null && params.has("previousAccountId") && !params.isNull("previousAccountId")
                    && !params.getString("previousAccountId").equals(token.getString("account_id"))) throw new IOException();
            JSONObject response = CodexProtocol.external(token); response.remove("type"); return response;
        });
        running = result;
        if (closed) { result.close(); throw new IOException("앱이 종료됐습니다."); }
        return result;
    }
    private void signIn(boolean device) {
        if (!busy.compareAndSet(false, true)) { message("ChatGPT 요청을 마친 뒤 다시 시도하세요."); return; }
        try { activity.startForegroundService(new Intent(activity, AuthKeepAliveService.class)); }
        catch (Exception e) { busy.set(false); message("로그인을 시작하지 못했습니다. 앱을 다시 열어 주세요."); return; }
        TextView text = new TextView(activity); int pad = (int)(24 * activity.getResources().getDisplayMetrics().density); text.setPadding(pad,pad,pad,pad);
        text.setText("보안 로그인을 준비하고 있습니다…"); text.setTextIsSelectable(true);
        AtomicBoolean cancelled = new AtomicBoolean();
        AlertDialog progress = new AlertDialog.Builder(activity).setTitle("ChatGPT 로그인").setView(text).setCancelable(false)
            .setNegativeButton("로그인 취소", (d,w) -> { cancelled.set(true); CodexRuntime r = running; if (r != null) new Thread(r::close, "codex-cancel").start(); }).create();
        progress.show(); if (progress.getWindow() != null) progress.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        work.execute(() -> {
            try (CodexRuntime r = runtime(true)) {
                if (cancelled.get()) return;
                JSONObject result = r.request("account/login/start", new JSONObject().put("type", device ? "chatgptDeviceCode" : "chatgpt"), 60);
                if (device) {
                    String code = result.getString("userCode");
                    ui(() -> text.setText("브라우저에서 아래 코드를 입력하세요.\n\n" + code + "\n\n승인 후 Kotoba로 돌아오세요. 코드 로그인이 차단되면 ChatGPT 보안 설정이나 기관 관리자에게 사용 허용을 확인하세요.")); open(result.optString("verificationUrl"));
                } else { ui(() -> text.setText("브라우저에서 본인 ChatGPT 계정으로 로그인한 뒤 Kotoba로 돌아오세요.\n\n연결이 안 되면 취소하고 ‘기기 코드로 로그인’을 선택하세요.")); open(result.getString("authUrl")); }
                JSONObject completed = r.login.get(10, TimeUnit.MINUTES);
                if (cancelled.get()) return;
                if (!completed.optBoolean("success")) throw new IOException(CodexProtocol.failure(completed.optString("error")));
                File auth = new File(r.home, "auth.json");
                if (!auth.isFile() || auth.length() > 256 * 1024) throw new IOException("로그인 결과를 보관하지 못했습니다. 다시 연결하세요.");
                JSONObject token = CodexProtocol.credentials(new JSONObject(new String(Files.readAllBytes(auth.toPath()), StandardCharsets.UTF_8)), null);
                storage.save(token);
                new PrivateStore(activity).save(new JSONObject()); // Retire old delegated-access tokens.
                message("ChatGPT 로그인을 저장했습니다. AI 연결에서 ChatGPT를 선택해 회화를 시작하세요.");
            } catch (Exception e) { if (!cancelled.get()) message(safeError(e)); }
            finally { running = null; busy.set(false); activity.stopService(new Intent(activity, AuthKeepAliveService.class)); ui(progress::dismiss); }
        });
    }
    private synchronized JSONObject tokens(boolean refresh) throws Exception {
        JSONObject previous = storage.load();
        if (!previous.has("access_token")) throw new IOException("계정 관리에서 ChatGPT에 새로 로그인하세요. 이전 앱의 로그인은 새 연결로 바꿔야 합니다.");
        if (refresh || previous.optLong("expires_at") < System.currentTimeMillis() / 1000 + 120) {
            JSONObject response = Net.json("https://auth.openai.com/oauth/token", null,
                "grant_type=refresh_token&client_id=" + Net.encode(CodexProtocol.CLIENT_ID) + "&refresh_token=" + Net.encode(previous.getString("refresh_token")), true);
            JSONObject next = CodexProtocol.credentials(response, previous); storage.save(next); return next;
        }
        return previous;
    }
    private void authenticate(CodexRuntime r) throws Exception { r.request("account/login/start", CodexProtocol.external(tokens(false)), 45); }
    void chooseModel() {
        if (!busy.compareAndSet(false, true)) { message("진행 중인 요청을 마친 뒤 모델을 선택하세요."); return; }
        work.execute(() -> {
            try (CodexRuntime r = runtime(false)) {
                authenticate(r); JSONArray data = r.request("model/list", new JSONObject().put("includeHidden", false).put("limit", 100), 45).getJSONArray("data");
                String[] labels = new String[data.length()+1], ids = new String[data.length()+1]; labels[0] = "자동 선택 (권장)"; ids[0] = "";
                for (int i=0;i<data.length();i++) { JSONObject m = data.getJSONObject(i); ids[i+1] = m.getString("model"); labels[i+1] = m.optString("displayName", ids[i+1]); }
                ui(() -> new AlertDialog.Builder(activity).setTitle("ChatGPT 회화·퀴즈 모델").setItems(labels, (d, index) -> {
                    model = ids[index]; activity.getPreferences(0).edit().putString("codex-model", model).apply(); message("ChatGPT 모델을 선택했습니다.");
                }).setNegativeButton("닫기", null).show());
            } catch (Exception e) { message(safeError(e)); }
            finally { running = null; busy.set(false); }
        });
    }
    void converse(JSONObject session, ConversationReply callback) {
        final JSONObject request;
        try { request = ConversationState.request(session); } catch (Exception e) { ui(() -> callback.completed(null, "회화 내용을 확인하지 못했습니다.")); return; }
        if (!busy.compareAndSet(false, true)) { ui(() -> callback.completed(null, "진행 중인 ChatGPT 요청을 먼저 마쳐 주세요.")); return; }
        work.execute(() -> {
            JSONObject reply = null; String failure = null;
            try (CodexRuntime r = runtime(false)) { authenticate(r);
                reply = ConversationState.assistant(r.generate(request.getString("instructions"), CodexProtocol.prompt(request.getJSONArray("input")), model, CodexProtocol.conversationSchema()));
            } catch (Exception e) { failure = safeError(e); }
            finally { running = null; busy.set(false); }
            JSONObject result = reply; String error = failure; ui(() -> callback.completed(result,error));
        });
    }
    void generate(String lessonText) {
        if (lessonText == null || lessonText.length() > 20000) return;
        if (!busy.compareAndSet(false, true)) { message("진행 중인 ChatGPT 요청을 먼저 마쳐 주세요."); return; }
        work.execute(() -> {
            try (CodexRuntime r = runtime(false)) {
                JSONObject lesson = new JSONObject(lessonText); authenticate(r);
                String instructions = "Create Japanese practice for Korean learners. Return ONLY JSON {\"questions\":[{\"type\":\"choice\",\"prompt\":\"...\",\"options\":[\"...\",\"...\",\"...\",\"...\"],\"answer\":\"exact option\",\"explanation\":\"Korean explanation comparing Korean and Japanese\"}]}. Create exactly 10 varied, distinct questions on the supplied lesson. Exactly one defensible answer per question. Natural Japanese. No markdown or tools.";
                String output = r.generate(instructions, lesson.toString(), model, null);
                events.send("kotoba-ai-quiz", new JSONObject().put("lessonId", lesson.getString("id")).put("text", output).toString());
            } catch (Exception e) { try { events.send("kotoba-ai-quiz", new JSONObject().put("error", safeError(e)).toString()); } catch (Exception ignored) { } }
            finally { running = null; busy.set(false); }
        });
    }
    private void logout() {
        if (busy.get()) { message("진행 중인 요청을 먼저 마쳐 주세요."); return; }
        new AlertDialog.Builder(activity).setMessage("이 휴대폰의 ChatGPT 연결을 해제할까요? 학습·대화 기록은 유지합니다.")
            .setPositiveButton("로그아웃", (d,w) -> work.execute(() -> {
                boolean revoked = true;
                try { JSONObject token = storage.load(); storage.save(new JSONObject());
                    if (token.has("refresh_token")) try { Net.json("https://auth.openai.com/oauth/revoke", null,
                        new JSONObject().put("token",token.getString("refresh_token")).put("token_type_hint","refresh_token").put("client_id",CodexProtocol.CLIENT_ID).toString(), false); }
                    catch (Exception e) { revoked = false; }
                    message(revoked ? "ChatGPT 연결을 해제했습니다." : "휴대폰에서 로그아웃했습니다. 원격 해제는 확인하지 못했으니 ChatGPT 보안 설정에서도 확인하세요.");
                } catch (Exception e) { message("저장된 연결을 지우지 못했습니다. 다시 시도하세요."); }
            })).setNegativeButton("취소", null).show();
    }
    private static String safeError(Exception e) {
        if (e instanceof IOException && e.getMessage() != null) return e.getMessage();
        if (e instanceof TimeoutException) return "로그인 시간이 초과됐습니다. 다시 로그인하거나 기기 코드 연결을 사용하세요.";
        return "ChatGPT 연결을 완료하지 못했습니다. 인터넷·계정의 Codex 권한을 확인하고 다시 시도하세요.";
    }
    void close() { closed = true; CodexRuntime r = running; if (r != null) new Thread(r::close, "codex-close").start(); work.shutdownNow(); activity.stopService(new Intent(activity, AuthKeepAliveService.class)); }
}
