package app.kotobapath.offline;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import androidx.webkit.WebViewAssetLoader;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Offline-first WebView UI. Authentication, AI requests, and updates stay native. */
public final class MainActivity extends Activity {
    static final String ORIGIN = "https://appassets.androidplatform.net";
    static final int EXPORT = 301, IMPORT = 302, RECOGNIZE = 303, INSTALL_VOICE = 304;
    private static final Set<String> ASSETS = new HashSet<>(Arrays.asList(
        "/", "/index.html", "/app.js", "/core.js", "/learning.js", "/native-store.js", "/companion.js", "/conversation.js", "/study.js",
        "/curriculum.json", "/kanji.json", "/style.css", "/icon.svg", "/icon-192.png", "/icon-512.png"));
    private static final Set<String> EXTERNAL_HOSTS = new HashSet<>(Arrays.asList(
        "chatgpt.com", "www.bunka.go.jp", "www.jlpt.jp", "www.irodori.jpf.go.jp"));
    private WebView web;
    private FrameLayout root;
    private ConversationStore conversations;
    private ConversationScreen conversation;
    private boolean conversationOpen;
    private ProgressDatabase progress;
    private ChatGptClient chatgpt;
    private GeminiClient gemini;
    private AppUpdater updater;
    private TextToSpeech tts;
    private JapaneseDictation dictation;
    private boolean speechReady;
    private boolean speechInitialised;
    private boolean awaitingVoiceSetup;
    private boolean voicePromptShowing;
    private int speechGeneration;
    private String pendingSpeech;
    private double pendingSpeechRate = 0.85;
    private boolean pageReady;
    private volatile String pendingExport;
    private final List<String> queuedEvents = new ArrayList<>();
    private final ExecutorService files = Executors.newSingleThreadExecutor();

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        progress = new ProgressDatabase(this);
        conversations = new ConversationStore(progress);
        chatgpt = new ChatGptClient(this, this::emit);
        gemini = new GeminiClient(this, this::emit);
        updater = new AppUpdater(this, this::emit);
        dictation = new JapaneseDictation(this, this::openSystemDictation, this::onDictationText);
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(247, 249, 245));
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets edge = insets.getInsets(
                    android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout()
                    | android.view.WindowInsets.Type.ime());
                view.setPadding(edge.left, edge.top, edge.right, edge.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        setContentView(root);
        root.requestApplyInsets();

        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        CookieManager.getInstance().setAcceptCookie(false);
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);
        WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
            .addPathHandler("/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (!isLocal(uri) || !"GET".equals(request.getMethod()) || !ASSETS.contains(uri.getPath()))
                    return denied(403, "Forbidden");
                if ("/".equals(uri.getPath())) uri = Uri.parse(ORIGIN + "/index.html");
                WebResourceResponse response = loader.shouldInterceptRequest(uri);
                if (response == null) return denied(404, "Not Found");
                Map<String, String> headers = new HashMap<>();
                headers.put("Cache-Control", "no-store");
                headers.put("X-Content-Type-Options", "nosniff");
                headers.put("Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self'; font-src 'self'; frame-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none'");
                response.setResponseHeaders(headers);
                if (uri.getPath().endsWith(".js")) response.setMimeType("text/javascript");
                if (uri.getPath().endsWith(".json")) response.setMimeType("application/json");
                response.setEncoding("UTF-8");
                return response;
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (isLocal(uri) && ("/".equals(uri.getPath()) || "/index.html".equals(uri.getPath()))) return false;
                if (request.isForMainFrame()) openExternal(uri.toString());
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                new AlertDialog.Builder(MainActivity.this).setMessage(message)
                    .setPositiveButton("확인", (d, w) -> result.confirm())
                    .setNegativeButton("취소", (d, w) -> result.cancel())
                    .setOnCancelListener(d -> result.cancel()).show();
                return true;
            }
        });
        web.addJavascriptInterface(new NativeBridge(), "KotobaNative");
        initialiseSpeech(false);
        if (Build.VERSION.SDK_INT >= 33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        web.loadUrl(ORIGIN + "/index.html");
        if (savedInstanceState != null && savedInstanceState.getBoolean("conversationOpen"))
            web.post(() -> openConversation(""));
    }
    private static boolean isLocal(Uri uri) {
        return "https".equals(uri.getScheme()) && "appassets.androidplatform.net".equals(uri.getHost())
            && uri.getPort() == -1 && uri.getUserInfo() == null;
    }
    private static WebResourceResponse denied(int status, String reason) {
        return new WebResourceResponse("text/plain", "UTF-8", status, reason,
            new HashMap<>(), new ByteArrayInputStream(new byte[0]));
    }
    private void showMessage(String message) {
        runOnUiThread(() -> Toast.makeText(this, message, Toast.LENGTH_LONG).show());
    }
    private static String reply(boolean ok, String error) {
        try {
            JSONObject object = new JSONObject(); object.put("ok", ok);
            if (error != null) object.put("error", error);
            return object.toString();
        } catch (Exception impossible) { return "{\"ok\":false}"; }
    }
    private void emit(String name, String value) {
        String script = "window.dispatchEvent(new CustomEvent(" + JSONObject.quote(name)
            + ",{detail:" + JSONObject.quote(value) + "}));";
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (conversationOpen && "kotoba-message".equals(name)) conversation.message(value);
            if (pageReady) web.evaluateJavascript(script, null); else queuedEvents.add(script);
        });
    }
    private void openExternal(String url) {
        runOnUiThread(() -> {
            Uri uri = Uri.parse(url);
            if (!"https".equals(uri.getScheme()) || !EXTERNAL_HOSTS.contains(uri.getHost())
                    || uri.getUserInfo() != null || uri.getPort() != -1) {
                showMessage("지원하지 않는 외부 링크입니다."); return;
            }
            try { startActivity(new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)); }
            catch (Exception e) { showMessage("이 링크를 열 수 있는 앱이 없습니다."); }
        });
    }
    private void initialiseSpeech(boolean retry) {
        int generation = ++speechGeneration;
        speechReady = false; speechInitialised = false;
        if (tts != null) { tts.stop(); tts.shutdown(); }
        tts = new TextToSpeech(this, status -> web.post(() -> {
            if (generation != speechGeneration || isFinishing() || isDestroyed()) return;
            speechInitialised = true; speechReady = status == TextToSpeech.SUCCESS;
            if (retry && pendingSpeech != null) {
                String text = pendingSpeech; double rate = pendingSpeechRate;
                pendingSpeech = null;
                if (offlineJapaneseVoice() != null) speakJapanese(text, rate);
                else showMessage("일본어 오프라인 음성 설치를 마친 뒤 듣기를 다시 눌러 주세요. 직접 입력으로도 학습할 수 있습니다.");
            }
        }));
    }
    private Voice offlineJapaneseVoice() {
        if (!speechReady || tts == null || tts.getVoices() == null) return null;
        Voice fallback = null;
        for (Voice voice : tts.getVoices()) {
            if (!"ja".equals(voice.getLocale().getLanguage()) || voice.isNetworkConnectionRequired()
                    || voice.getFeatures() != null && voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
            if ("JP".equals(voice.getLocale().getCountry())) return voice;
            fallback = voice;
        }
        return fallback;
    }
    private void promptJapaneseVoiceInstall() {
        runOnUiThread(() -> {
            if (voicePromptShowing || isFinishing() || isDestroyed()) return;
            voicePromptShowing = true;
            AlertDialog dialog = new AlertDialog.Builder(this).setTitle("일본어 음성 설치")
                .setMessage("일본어 오프라인 음성이 없거나 사용할 수 없습니다. 설치 화면에서 ‘일본어(일본)’를 선택해 음성 데이터를 다운로드하세요. 설치에는 인터넷 연결이 필요할 수 있습니다. 돌아오면 음성을 다시 확인합니다.")
                .setPositiveButton("음성 설치 화면 열기", (d, w) -> openJapaneseVoiceInstaller())
                .setNeutralButton("Android 음성 설정", (d, w) -> openVoiceSettings())
                .setNegativeButton("나중에", null).create();
            dialog.setOnDismissListener(d -> voicePromptShowing = false); dialog.show();
        });
    }
    private void openJapaneseVoiceInstaller() {
        awaitingVoiceSetup = true;
        String engine = tts == null ? null : tts.getDefaultEngine();
        Intent install = new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
        if (engine != null && !engine.isEmpty()) install.setPackage(engine);
        try { startActivityForResult(install, INSTALL_VOICE); }
        catch (Exception error) {
            // Some OEM engines expose installation only through Android's TTS settings.
            openVoiceSettings();
        }
    }
    private void openVoiceSettings() {
        awaitingVoiceSetup = true;
        try { startActivity(new Intent("com.android.settings.TTS_SETTINGS")); }
        catch (Exception error) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); }
            catch (Exception unavailable) { awaitingVoiceSetup = false; showMessage("휴대폰 설정에서 ‘텍스트 음성 변환’을 열고 일본어 음성을 설치해 주세요."); }
        }
    }
    private void refreshVoiceAfterSetup() {
        if (awaitingVoiceSetup) { awaitingVoiceSetup = false; initialiseSpeech(true); }
    }
    private void speakJapanese(String text, double rate) {
        runOnUiThread(() -> {
            if (!speechInitialised) { showMessage("음성 엔진을 준비 중입니다. 잠시 후 다시 눌러 주세요."); return; }
            Voice selected = offlineJapaneseVoice();
            if (selected == null || tts.setVoice(selected) != TextToSpeech.SUCCESS) {
                pendingSpeech = text; pendingSpeechRate = rate; promptJapaneseVoiceInstall(); return;
            }
            tts.setSpeechRate((float) Math.max(0.5, Math.min(1.2, rate)));
            if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "kotoba") == TextToSpeech.ERROR)
                showMessage("일본어 음성을 재생하지 못했습니다. 음성 출력 설정을 확인하세요.");
        });
    }
    private void handleBack() {
        if (conversationOpen) { if (conversation.save()) closeConversation(); return; }
        web.evaluateJavascript("window.kotobaBack ? window.kotobaBack() : false", result -> {
            if (!"true".equals(result)) new AlertDialog.Builder(this)
                .setMessage("앱을 종료할까요? 저장된 학습 기록은 유지됩니다.")
                .setPositiveButton("종료", (d, w) -> finish())
                .setNegativeButton("계속 학습", null).show();
        });
    }
    @Override public void onBackPressed() { handleBack(); }
    private void openConversation(String setup) {
        if (conversationOpen || isFinishing() || isDestroyed()) return;
        if (tts != null) tts.stop();
        if (conversation != null && conversation.isBusy()) conversation.showAgain();
        else {
            if (conversation != null) conversation.dispose();
            conversation = new ConversationScreen(this, chatgpt, gemini, conversations, new ConversationScreen.Hooks() {
                public void close() { closeConversation(); }
                public void changed() { emit("kotoba-progress-reload", ""); }
                public void speak(String text) { speakJapanese(text, 0.85); }
                public void recognize() { startDictation(); }
                public void installVoice() { new NativeBridge().installJapaneseVoice(); }
                public void basicPractice() { closeConversation(); emit("kotoba-basic-practice", ""); }
            }, setup);
        }
        conversationOpen = true; web.setVisibility(View.GONE);
        root.addView(conversation, new FrameLayout.LayoutParams(-1, -1));
    }
    private void closeConversation() {
        if (!conversationOpen) return;
        conversation.hide(); root.removeView(conversation); conversationOpen = false;
        if (tts != null) tts.stop();
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
            .hideSoftInputFromWindow(root.getWindowToken(), 0);
        web.setVisibility(View.VISIBLE); emit("kotoba-progress-reload", "");
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        if (conversationOpen) conversation.save();
        out.putBoolean("conversationOpen", conversationOpen); super.onSaveInstanceState(out);
    }
    @Override protected void onPause() {
        dictation.cancel();
        if (tts != null) tts.stop();
        if (conversationOpen) conversation.pause();
        super.onPause();
    }
    @Override protected void onResume() { super.onResume(); if (updater != null) updater.resume(); if (conversationOpen) conversation.resume(); refreshVoiceAfterSetup(); }
    @Override protected void onDestroy() {
        speechGeneration++;
        dictation.close();
        if (conversation != null) conversation.dispose();
        if (chatgpt != null) chatgpt.close();
        if (gemini != null) gemini.close();
        if (updater != null) updater.close();
        if (tts != null) { tts.stop(); tts.shutdown(); }
        files.shutdown();
        if (web != null) { web.removeJavascriptInterface("KotobaNative"); web.destroy(); }
        // In-flight file jobs may still read the database; close it after they finish.
        new Thread(() -> {
            try { files.awaitTermination(20, java.util.concurrent.TimeUnit.SECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            progress.close();
        }, "kotoba-close").start();
        super.onDestroy();
    }

    public final class NativeBridge {
        @JavascriptInterface public String loadProgress() {
            try {
                String state = progress.load();
                JSONObject response = new JSONObject(); response.put("ok", true);
                response.put("state", state == null ? JSONObject.NULL : new JSONObject(state));
                return response.toString();
            } catch (Exception e) { return reply(false, "학습 기록을 읽지 못했습니다. 기존 데이터는 지우지 않았습니다."); }
        }
        @JavascriptInterface public String saveProgress(String state) {
            try { synchronized (progress) { progress.save(conversations.mergeLearning(state)); } return reply(true, null); }
            catch (Exception e) { return reply(false, "저장에 실패했습니다. 기기의 여유 공간을 확인하고 백업하세요."); }
        }
        @JavascriptInterface public String restoreProgress(String state) {
            if (conversation != null && conversation.isBusy()) return reply(false, "회화 응답을 받은 뒤 백업을 복원해 주세요.");
            try { progress.save(new JSONObject(state).put("conversations", ConversationState.history(new JSONObject(state).optJSONArray("conversations"))).toString()); return reply(true, null); }
            catch (Exception e) { return reply(false, "복원하지 못했습니다. 기존 기록을 유지합니다."); }
        }
        @JavascriptInterface public String resetProgress(String state) {
            if (conversation != null && conversation.isBusy()) return reply(false, "회화 응답을 받은 뒤 기록을 초기화해 주세요.");
            try { progress.reset(state); return reply(true, null); }
            catch (Exception e) { return reply(false, "초기화하지 못했습니다. 기존 기록을 유지합니다."); }
        }
        @JavascriptInterface public void ready() {
            runOnUiThread(() -> {
                pageReady = true;
                for (String script : queuedEvents) web.evaluateJavascript(script, null);
                queuedEvents.clear();
                updater.check(false);
            });
        }
        @JavascriptInterface public void connectChatGpt() { chatgpt.accountDialog(); }
        @JavascriptInterface public void connectGemini() { gemini.settings(); }
        @JavascriptInterface public void chooseChatGptModel() { chatgpt.chooseModel(); }
        @JavascriptInterface public void requestAiQuiz(String lesson) { chatgpt.generate(lesson); }
        @JavascriptInterface public void openConversation(String setup) {
            if (setup == null || setup.length() > 4000) return;
            runOnUiThread(() -> MainActivity.this.openConversation(setup));
        }
        @JavascriptInterface public void updateSettings() { updater.settings(); }
        @JavascriptInterface public void exportBackup(String state) {
            try { synchronized (progress) { pendingExport = conversations.mergeLearning(state); ProgressDatabase.validate(pendingExport); } }
            catch (Exception e) { showMessage("백업할 기록을 확인하지 못했습니다."); return; }
            runOnUiThread(() -> {
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json").putExtra(Intent.EXTRA_TITLE, "kotoba-backup-"
                        + new SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(new java.util.Date()) + ".json");
                try { startActivityForResult(intent, EXPORT); }
                catch (Exception e) { showMessage("파일 저장 앱을 열 수 없습니다."); }
            });
        }
        @JavascriptInterface public void importBackup() {
            runOnUiThread(() -> {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*");
                try { startActivityForResult(intent, IMPORT); }
                catch (Exception e) { showMessage("파일 선택 앱을 열 수 없습니다."); }
            });
        }
        @JavascriptInterface public void speak(String text, double rate) {
            if (text != null && text.length() <= 4000) speakJapanese(text, rate);
        }
        @JavascriptInterface public void stopSpeaking() { runOnUiThread(() -> { if (tts != null) tts.stop(); }); }
        @JavascriptInterface public void openLink(String url) { if (url != null && url.length() < 2048) openExternal(url); }
        @JavascriptInterface public void copyText(String text) {
            if (text == null || text.length() > 20000) return;
            runOnUiThread(() -> ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("회화 연습 지시문", text)));
        }
        @JavascriptInterface public void voiceSettings() {
            runOnUiThread(() -> openVoiceSettings());
        }
        @JavascriptInterface public void installJapaneseVoice() {
            runOnUiThread(() -> {
                if (offlineJapaneseVoice() != null) showMessage("일본어 오프라인 음성이 설치돼 있습니다. 듣기 버튼으로 재생할 수 있습니다.");
                else promptJapaneseVoiceInstall();
            });
        }
        @JavascriptInterface public void recognize() {
            runOnUiThread(MainActivity.this::startDictation);
        }
    }

    private void startDictation() {
        if (tts != null) tts.stop();
        dictation.start();
    }
    private void openSystemDictation() {
        Intent intent = JapaneseDictation.intent().putExtra(RecognizerIntent.EXTRA_PROMPT, "일본어로 말해 주세요.");
        try { startActivityForResult(intent, RECOGNIZE); }
        catch (android.content.ActivityNotFoundException | SecurityException e) {
            showMessage("사용할 수 있는 음성 입력 앱이 없습니다. 일본어 답변을 직접 입력하세요.");
        }
    }
    private void onDictationText(String text) {
        if (conversationOpen) conversation.recognized(text);
        else emit("kotoba-speech", text);
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == JapaneseDictation.PERMISSION_REQUEST) dictation.onPermissionResult();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == INSTALL_VOICE) { refreshVoiceAfterSetup(); return; }
        if (requestCode == RECOGNIZE) {
            if (resultCode == RESULT_OK && data != null) {
                ArrayList<String> words = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (words != null && !words.isEmpty() && words.get(0) != null && !words.get(0).trim().isEmpty())
                    onDictationText(words.get(0));
                else showMessage("일본어 문장을 듣지 못했어요. 다시 말하거나 직접 입력하세요.");
            } else if (resultCode != RESULT_CANCELED) {
                showMessage("시스템 음성 입력을 완료하지 못했어요. 마이크 권한과 음성 입력 앱을 확인해 주세요.");
            }
            return;
        }
        if (resultCode != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null || !"content".equals(uri.getScheme())) return;
        files.execute(() -> {
            try {
                if (requestCode == EXPORT) {
                    String state = pendingExport != null ? pendingExport : progress.load();
                    if (state == null) throw new IllegalStateException("No state saved");
                    try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new java.io.IOException("No output stream");
                        out.write(state.getBytes(StandardCharsets.UTF_8)); out.flush();
                    }
                    emit("kotoba-message", "백업 파일을 저장했습니다.");
                    pendingExport = null;
                } else if (requestCode == IMPORT) {
                    String state;
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new java.io.IOException("No input stream");
                        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                        byte[] buffer = new byte[8192]; int n;
                        while ((n = in.read(buffer)) != -1) {
                            if (bytes.size() + n > ProgressDatabase.MAX_BYTES) throw new java.io.IOException("File too large");
                            bytes.write(buffer, 0, n);
                        }
                        state = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
                    }
                    ProgressDatabase.validate(state);
                    // JavaScript validates all lesson and kanji IDs and asks before replacing anything.
                    emit("kotoba-import", state);
                }
            } catch (Exception e) {
                emit("kotoba-message", requestCode == IMPORT
                    ? "백업을 읽지 못했습니다. 코토바 JSON 파일인지, 5MB 이하인지 확인하세요. 기존 기록은 유지됩니다."
                    : "백업 파일을 저장하지 못했습니다. 저장 위치와 여유 공간을 확인하세요.");
            }
        });
    }
}
