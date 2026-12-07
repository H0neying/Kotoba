package app.kotobapath.offline;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.HttpsURLConnection;

/** Each user supplies their own key on their phone. Never embedded in APK or exposed to JS. */
final class GeminiClient {
    private final Activity activity;
    private final ChatGptClient.Events events;
    private final PrivateStore storage;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile boolean closed;
    GeminiClient(Activity activity, ChatGptClient.Events events) {
        this.activity = activity; this.events = events; storage = new PrivateStore(activity, "gemini-key", ".gemini.key");
    }
    private void ui(Runnable action) { activity.runOnUiThread(() -> { if (!closed && !activity.isDestroyed() && !activity.isFinishing()) action.run(); }); }
    private void message(String value) { events.send("kotoba-message", value); }
    void settings() {
        ui(() -> {
            LinearLayout form = new LinearLayout(activity); form.setOrientation(LinearLayout.VERTICAL); int pad = (int)(20 * activity.getResources().getDisplayMetrics().density); form.setPadding(pad, 0, pad, 0);
            TextView info = new TextView(activity); info.setText("본인의 Google AI Studio API 키를 이 휴대폰에만 등록합니다. 무료 제공량을 쓰려면 결제를 연결하지 않은 프로젝트를 사용하세요. 키만으로 프로젝트의 결제 상태를 앱이 확인할 수는 없습니다. 유료 프로젝트의 키를 사용하면 Google 요금이 발생할 수 있습니다.\n\n무료 제공량에는 한도가 있으며 대화가 Google 서비스 개선에 사용될 수 있습니다. 기본 모델: Gemini 3.1 Flash-Lite. 키는 암호화하여 보관하고 학습 백업에서 제외합니다."); form.addView(info);
            EditText key = new EditText(activity); key.setHint("Gemini API 키 · 기존 키는 표시하지 않음");
            key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); key.setSingleLine(true); key.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS); form.addView(key);
            ScrollView scroll = new ScrollView(activity); scroll.addView(form);
            TextView status = new TextView(activity); form.addView(status);
            AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("Gemini 무료 API 연결").setView(scroll)
                .setPositiveButton("키 확인 후 저장", null).setNeutralButton("무료 키 만들기", null)
                .setNegativeButton("닫기", null).create();
            dialog.setOnShowListener(d -> {
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> openStudio());
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String candidate = GeminiProtocol.normalizeKey(key.getText().toString());
                if (!GeminiProtocol.isHeaderSafeKey(candidate)) { key.setError("AI Studio에서 실제 API 키 값만 복사해 주세요. 빈 값·파일·URL은 등록할 수 없습니다."); return; }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                key.setEnabled(false); status.setText("Google에서 키와 모델 사용 권한을 확인하고 있습니다…");
                work.execute(() -> {
                    try { request(candidate, null); storage.save(new JSONObject().put("key", candidate)); ui(() -> { key.setText(""); dialog.dismiss(); message("Gemini 키를 확인하고 저장했습니다. 새 연습에서 Gemini를 선택하세요."); }); }
                    catch (Exception error) { ui(() -> { dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true); key.setEnabled(true);
                        String failure = error instanceof java.io.IOException ? error.getMessage() : "키 확인 또는 보관에 실패했습니다. 인터넷과 기기 저장소를 확인해 주세요.";
                        status.setText(failure); key.setError("키를 저장하지 않았습니다. 아래 안내를 확인해 주세요."); }); }
                });
                });
            });
            dialog.show(); if (dialog.getWindow() != null) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        });
    }
    void removeKey() {
        ui(() -> new AlertDialog.Builder(activity).setMessage("이 휴대폰에 저장한 Gemini 키를 지울까요? 대화와 학습 기록은 유지합니다.")
            .setPositiveButton("키 삭제", (d,w) -> work.execute(() -> { try { storage.save(new JSONObject()); message("휴대폰에서 Gemini 키를 지웠습니다. 원격 키 폐기는 AI Studio에서 할 수 있습니다."); } catch (Exception e) { message("키를 지우지 못했습니다."); } }))
            .setNegativeButton("취소", null).show());
    }
    private void openStudio() {
        try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/api-keys")).addCategory(Intent.CATEGORY_BROWSABLE)); }
        catch (Exception error) { message("브라우저에서 Google AI Studio를 열어 API 키를 만드세요."); }
    }
    private JSONObject request(String key, JSONObject body) throws Exception {
        for (int retries = 0; ; retries++) {
            try { return attempt(key, body); }
            catch (Unavailable error) {
                long delay = GeminiProtocol.retryDelay(503, retries);
                if (delay < 0 || closed) throw new java.io.IOException(GeminiProtocol.error(503));
                message("Gemini 서버가 혼잡합니다. 잠시 뒤 다시 연결합니다 (" + (retries + 1) + "/2).");
                Thread.sleep(delay + java.util.concurrent.ThreadLocalRandom.current().nextInt(251));
                if (closed) throw new java.io.IOException("요청이 취소됐습니다.");
            }
        }
    }
    private static final class Unavailable extends java.io.IOException { }
    private JSONObject attempt(String key, JSONObject body) throws Exception {
        HttpsURLConnection connection = Net.connect(GeminiProtocol.BASE + (body == null ? "" : ":generateContent"), null);
        try {
            connection.setRequestProperty("x-goog-api-key", key); connection.setRequestProperty("Accept", "application/json");
            if (body != null) { connection.setRequestMethod("POST"); connection.setDoOutput(true); connection.setRequestProperty("Content-Type", "application/json");
                try (java.io.OutputStream out = connection.getOutputStream()) { out.write(body.toString().getBytes(StandardCharsets.UTF_8)); } }
            int status = connection.getResponseCode();
            if (status == 503) throw new Unavailable();
            if (status != 200) throw new java.io.IOException(GeminiProtocol.error(status));
            return new JSONObject(Net.read(connection.getInputStream(), 512 * 1024));
        } finally { connection.disconnect(); }
    }
    void converse(JSONObject session, ChatGptClient.ConversationReply callback) {
        final JSONObject body;
        try { body = GeminiProtocol.request(session); } catch (Exception e) { ui(() -> callback.completed(null, "회화 내용을 확인하지 못했습니다.")); return; }
        if (!busy.compareAndSet(false, true)) { ui(() -> callback.completed(null, "Gemini 응답을 기다리고 있습니다.")); return; }
        work.execute(() -> {
            JSONObject reply = null; String failure = null;
            try {
                String key = GeminiProtocol.normalizeKey(storage.load().optString("key"));
                if (!GeminiProtocol.isHeaderSafeKey(key)) throw new java.io.IOException("계정·설정 → Gemini API 키 연결에서 본인 키를 먼저 등록해 주세요.");
                reply = GeminiProtocol.reply(request(key, body));
            } catch (Exception e) { failure = e instanceof java.io.IOException ? e.getMessage() : "Gemini 연결을 확인하지 못했습니다. API 키 설정과 인터넷을 확인하세요."; }
            finally { busy.set(false); }
            JSONObject message = reply; String error = failure; ui(() -> callback.completed(message, error));
        });
    }
    void close() { closed = true; work.shutdownNow(); }
}
