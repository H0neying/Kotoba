package app.kotobapath.offline;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Android views for conversation; credentials, prompts and network never enter a WebView. */
@android.annotation.SuppressLint("ViewConstructor") // Constructed with native dependencies, never inflated from XML.
final class ConversationScreen extends LinearLayout {
    interface Hooks { void close(); void changed(); void speak(String text); void recognize(); void installVoice(); void basicPractice(); }
    private static final int INK = Color.rgb(36, 57, 46), MUTED = Color.rgb(82, 100, 88);
    private final Activity activity;
    private final ChatGptClient chatgpt;
    private final GeminiClient gemini;
    private final ConversationStore storage;
    private final Hooks hooks;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable saveDraft = this::save;
    private final LinearLayout body;
    private final TextView status;
    private JSONObject session;
    private EditText input;
    private ScrollView transcript;
    private volatile boolean busy;
    private boolean attached = true, resumed = true;
    private String failure;

    ConversationScreen(Activity activity, ChatGptClient chatgpt, GeminiClient gemini, ConversationStore storage, Hooks hooks, String setup) {
        super(activity); this.activity = activity; this.chatgpt = chatgpt; this.gemini = gemini; this.storage = storage; this.hooks = hooks;
        setOrientation(VERTICAL); setBackgroundColor(Color.rgb(247, 249, 245)); setPadding(dp(16), dp(8), dp(16), dp(8));
        LinearLayout bar = row(); bar.addView(button("‹ 돌아가기", () -> { if (save()) hooks.close(); }));
        TextView title = text("회화 연습", 21, true); bar.addView(title, new LayoutParams(0, -2, 1));
        bar.addView(button("계정·설정", this::accountMenu)); addView(bar);
        LinearLayout navigation = row(); navigation.addView(button("새 연습", () -> { if (busy) notice("응답을 받은 뒤 새 연습을 시작해 주세요."); else if (save()) setup(null); }));
        navigation.addView(button("대화 기록", this::history)); addView(navigation);
        status = text("", 13, false); status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); addView(status);
        body = column(); addView(body, new LayoutParams(-1, 0, 1));
        try {
            if (setup != null && !setup.isEmpty()) { setup(new JSONObject(setup)); return; }
            JSONArray sessions = storage.load();
            if (sessions.length() > 0) { session = sessions.getJSONObject(sessions.length() - 1); conversation(); }
            else setup(null);
        } catch (Exception error) { setup(null); notice("대화 기록을 읽지 못했습니다. 기존 기록은 지우지 않았습니다."); }
    }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private LinearLayout column() { LinearLayout v = new LinearLayout(activity); v.setOrientation(VERTICAL); return v; }
    private LinearLayout row() { LinearLayout v = new LinearLayout(activity); v.setGravity(Gravity.CENTER_VERTICAL); v.setOrientation(HORIZONTAL); return v; }
    private TextView text(String value, int size, boolean bold) {
        TextView v = new TextView(activity); v.setText(value); v.setTextSize(size); v.setTextColor(bold ? INK : MUTED);
        v.setPadding(dp(4), dp(6), dp(4), dp(6)); if (bold) v.setTypeface(null, Typeface.BOLD); return v;
    }
    private Button button(String label, Runnable action) {
        Button b = new Button(activity); b.setText(label); b.setAllCaps(false); b.setTextSize(13); b.setTextColor(INK);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(dp(48)); b.setPadding(dp(10), 0, dp(10), 0);
        b.setOnClickListener(v -> action.run()); return b;
    }
    private EditText edit(String hint, int max) {
        EditText v = new EditText(activity); v.setTextSize(16); v.setHint(hint); v.setTextColor(INK);
        v.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        v.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)}); v.setMaxLines(4); return v;
    }
    private Spinner spinner(String[] choices, String selected) {
        Spinner v = new Spinner(activity); ArrayAdapter<String> adapter = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item, choices);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item); v.setAdapter(adapter);
        for (int i = 0; i < choices.length; i++) if (choices[i].equals(selected)) v.setSelection(i); return v;
    }
    private void notice(String value) { status.setText(value == null ? "회화 요청을 완료하지 못했습니다." : value); }
    private void setup(JSONObject lesson) {
        session = null; input = null; failure = null; body.removeAllViews(); notice("Gemini 또는 내 ChatGPT로 일본어를 연습하세요.");
        ScrollView scroll = new ScrollView(activity); LinearLayout form = column(); scroll.addView(form); body.addView(scroll);
        form.addView(text("어떤 대화를 해 볼까요?", 24, true));
        form.addView(text("AI 연결", 14, true)); Spinner providers = spinner(new String[]{"Gemini · 본인 무료 API 키", "ChatGPT · 지원 계정·사용 권한"}, "Gemini · 본인 무료 API 키"); form.addView(providers, new LayoutParams(-1, dp(52)));
        String lessonScene = lesson == null ? "" : lesson.optString("scene");
        java.util.List<String> choices = new java.util.ArrayList<>(java.util.Arrays.asList(ConversationState.SCENES));
        if (!lessonScene.isEmpty()) choices.add(0, lessonScene);
        form.addView(text("상황", 14, true)); Spinner scenes = spinner(choices.toArray(new String[0]), lessonScene.isEmpty() ? "카페에서 주문하기" : lessonScene); form.addView(scenes, new LayoutParams(-1, dp(52)));
        form.addView(text("연습 단계", 14, true)); Spinner levels = spinner(ConversationState.LEVELS, lesson == null ? "N5" : lesson.optString("level", "N5"));
        form.addView(levels, new LayoutParams(-1, dp(52)));
        form.addView(text("원하는 연습 규칙 · 선택", 14, true)); EditText guide = edit("예: 천천히 질문하고, 틀리면 핵심 오류 하나만 설명해 줘", 1200);
        if (lesson != null) guide.setText(lesson.optString("guide")); form.addView(guide, new LayoutParams(-1, -2));
        if (!lessonScene.isEmpty()) form.addView(text("수업 상황: " + lessonScene, 15, false));
        form.addView(text("대화와 연습 규칙을 선택한 AI에 보냅니다. Gemini는 본인 API 키, ChatGPT는 지원 계정과 사용 권한이 필요합니다. 무료 ChatGPT 로그인만으로 GPT 사용 권한이 생기지는 않습니다. SNU 등 기관 워크스페이스의 외부 연결 정책은 관리자가 설정합니다.", 13, false));
        form.addView(text("Gemini 무료 제공량에는 한도가 있고 대화가 Google 서비스 개선에 사용될 수 있습니다. 결제 프로젝트의 키는 요금이 발생할 수 있습니다. 최근 대화 10개는 SQLite·백업에 저장하며, 키는 백업에서 제외합니다. 말하기 인식 앱은 인터넷을 사용할 수 있습니다.", 13, false));
        form.addView(button("Gemini API 키 연결 · 무료 제공량", gemini::settings));
        form.addView(button("Continue with ChatGPT · 계정 관리", chatgpt::accountDialog));
        form.addView(button("회화 시작", () -> {
            try {
                String scene = scenes.getSelectedItem().toString();
                session = ConversationState.create(scene, levels.getSelectedItem().toString(), guide.getText().toString(), System.currentTimeMillis());
                session.put("provider", providers.getSelectedItemPosition() == 0 ? "gemini" : "chatgpt");
                if (save()) { conversation(); request(); }
            } catch (Exception error) { notice("회화를 준비하지 못했습니다. 저장 공간을 확인해 주세요."); }
        }));
        form.addView(button("로그인 없이 기본 따라 말하기", hooks::basicPractice));
    }
    private void accountMenu() {
        String[] options = {"Continue with ChatGPT · 계정 관리", "ChatGPT 퀴즈·회화 모델 선택", "일본어 음성 설치·확인", "현재 대화 삭제", "Gemini API 키 연결", "휴대폰의 Gemini 키 삭제", "SNU·무료 계정 로그인 도움말"};
        new AlertDialog.Builder(activity).setTitle("AI 회화 설정").setItems(options, (d, which) -> {
            if (which == 0) { if (busy) notice("응답을 받은 뒤 계정을 바꿔 주세요."); else chatgpt.accountDialog(); }
            else if (which == 1) { if (!busy) chatgpt.chooseModel(); }
            else if (which == 2) hooks.installVoice();
            else if (which == 4) { if (!busy) gemini.settings(); }
            else if (which == 5) { if (!busy) gemini.removeKey(); }
            else if (which == 6) new AlertDialog.Builder(activity).setTitle("로그인·사용 권한 안내")
                .setMessage("3p_delegated_access_policy_denied는 워크스페이스가 외부 앱 권한 위임을 거부했다는 안내입니다. SNU 관리자에게 외부 앱·ChatGPT 사용량 공유 허용을 문의하세요. 앱에서는 기관 정책을 우회할 수 없습니다.\n\n무료 ChatGPT 계정으로 GPT 사용량을 공유할 수는 없습니다. Gemini 무료 제공량을 쓰거나, 사용 권한이 있는 개인 ChatGPT 계정을 새로 연결하세요. 기존 연결은 등록 당시 워크스페이스에 묶여 있으므로 다른 워크스페이스를 연결하려면 계정 추가를 사용하세요.")
                .setPositiveButton("확인", null).show();
            else if (which == 3 && session != null && !busy) new AlertDialog.Builder(activity).setMessage("현재 대화 기록을 이 휴대폰에서 삭제할까요?")
                .setPositiveButton("삭제", (a, b) -> { try { storage.remove(session.getString("id")); setup(null); } catch (Exception e) { notice("대화를 삭제하지 못했습니다."); } })
                .setNegativeButton("취소", null).show();
        }).setNegativeButton("닫기", null).show();
    }
    private void history() {
        if (busy) { notice("응답을 받은 뒤 다른 대화를 열어 주세요."); return; }
        if (!save()) return;
        try {
            JSONArray sessions = storage.load(); if (sessions.length() == 0) { notice("아직 저장한 대화가 없습니다."); return; }
            String[] names = new String[sessions.length()]; SimpleDateFormat format = new SimpleDateFormat("M/d HH:mm", Locale.KOREA);
            for (int i = 0; i < names.length; i++) { JSONObject s = sessions.getJSONObject(names.length - i - 1);
                names[i] = s.getString("scene") + " · " + s.getString("level") + " · " + format.format(new Date(s.getLong("updatedAt"))); }
            new AlertDialog.Builder(activity).setTitle("최근 대화 10개").setItems(names, (d, which) -> {
                try { session = sessions.getJSONObject(names.length - which - 1); failure = null; conversation(); }
                catch (Exception e) { notice("대화를 열지 못했습니다."); }
            }).setNegativeButton("닫기", null).show();
        } catch (Exception error) { notice("대화 기록을 읽지 못했습니다."); }
    }
    private void conversation() {
        body.removeAllViews(); input = null;
        try {
            body.addView(text(session.getString("scene") + " · " + session.getString("level") + " · " + providerName(), 18, true));
            LinearLayout preferences = row(); CheckBox translation = new CheckBox(activity), audio = new CheckBox(activity);
            translation.setText("한국어 해석"); translation.setTextSize(13); translation.setChecked(session.optBoolean("showTranslation"));
            audio.setText("자동 듣기"); audio.setTextSize(13); audio.setChecked(session.optBoolean("autoSpeak")); preferences.addView(translation); preferences.addView(audio); body.addView(preferences);
            translation.setOnCheckedChangeListener((b, checked) -> { try { rememberDraft(); session.put("showTranslation", checked); save(); conversation(); } catch (Exception e) { notice("설정을 저장하지 못했습니다."); } });
            audio.setOnCheckedChangeListener((b, checked) -> { try { session.put("autoSpeak", checked); save(); } catch (Exception e) { notice("설정을 저장하지 못했습니다."); } });
            transcript = new ScrollView(activity); transcript.setFillViewport(true); LinearLayout messages = column(); transcript.addView(messages);
            body.addView(transcript, new LayoutParams(-1, 0, 1)); JSONArray list = session.getJSONArray("messages");
            for (int i = 0; i < list.length(); i++) {
                JSONObject message = list.getJSONObject(i); boolean assistant = "assistant".equals(message.getString("role"));
                LinearLayout card = column(); GradientDrawable background = new GradientDrawable(); background.setColor(assistant ? Color.WHITE : Color.rgb(222, 236, 215)); background.setCornerRadius(dp(14));
                card.setBackground(background); card.setPadding(dp(12), dp(8), dp(12), dp(8)); LayoutParams spacing = new LayoutParams(-1, -2); spacing.setMargins(0, dp(6), 0, dp(6)); messages.addView(card, spacing);
                card.addView(text(assistant ? providerName() : "나", 12, true)); TextView japanese = text(message.getString("text"), 19, false); japanese.setTextColor(INK); japanese.setTextLocale(Locale.JAPAN); japanese.setTextIsSelectable(true); card.addView(japanese);
                if (assistant) {
                    if (session.optBoolean("showTranslation")) card.addView(text(message.optString("translation"), 15, false));
                    if (!message.optString("feedback").isEmpty()) card.addView(text("표현 다듬기·복습\n" + message.getString("feedback"), 14, false));
                    LinearLayout actions = row(); actions.addView(button("일본어 듣기", () -> hooks.speak(message.optString("text"))));
                    TextView hint = text(message.optString("hint"), 15, false); hint.setVisibility(GONE);
                    if (!message.optString("hint").isEmpty()) actions.addView(button("답변 힌트", () -> hint.setVisibility(hint.getVisibility() == VISIBLE ? GONE : VISIBLE)));
                    card.addView(actions); card.addView(hint);
                }
            }
            boolean awaiting = ConversationState.awaiting(session), full = list.length() >= ConversationState.MAX_MESSAGES;
            if (busy) notice(providerName() + "가 답변하고 있습니다…");
            else if (failure != null) notice(failure);
            else if (full) notice("15차례 연습을 마쳤습니다. 새 연습에서 다른 상황에 도전해 보세요.");
            else notice("말하거나 직접 입력한 뒤 보내세요. AI 교정에는 오류가 있을 수 있습니다.");
            if (awaiting && !busy) {
                LinearLayout retry = row(); retry.addView(button("답변 다시 요청", this::request));
                if (list.length() > 0) retry.addView(button("내 답변 수정", () -> {
                    try { JSONObject last = list.getJSONObject(list.length() - 1); list.remove(list.length() - 1); session.put("draft", last.getString("text")); failure = null; save(); conversation(); }
                    catch (Exception e) { notice("답변을 수정하지 못했습니다."); }
                })); body.addView(retry);
            }
            input = edit("일본어 답변 · 최대 600자", ConversationState.MAX_INPUT); input.setContentDescription("일본어 회화 답변"); input.setText(session.optString("draft"));
            input.setEnabled(!busy && !awaiting && !full); body.addView(input, new LayoutParams(-1, -2));
            input.addTextChangedListener(new TextWatcher() { public void beforeTextChanged(CharSequence s, int start, int count, int after) {} public void onTextChanged(CharSequence s, int start, int before, int count) { handler.removeCallbacks(saveDraft); handler.postDelayed(saveDraft, 700); } public void afterTextChanged(Editable s) {} });
            LinearLayout sendBar = row(); Button mic = button("말하기", () -> { if (save()) hooks.recognize(); }); mic.setEnabled(input.isEnabled());
            Button send = button("보내기", this::send); send.setEnabled(input.isEnabled()); sendBar.addView(mic); sendBar.addView(send); body.addView(sendBar);
            transcript.post(() -> transcript.fullScroll(View.FOCUS_DOWN));
        } catch (Exception error) { notice("대화를 표시하지 못했습니다. 돌아간 뒤 다시 열어 주세요."); }
    }
    private void rememberDraft() throws Exception { if (session != null && input != null) session.put("draft", input.getText().toString()); }
    boolean save() {
        handler.removeCallbacks(saveDraft); if (session == null) return true;
        try { rememberDraft(); storage.save(session); return true; }
        catch (Exception error) { notice("대화를 저장하지 못했습니다. 저장 공간을 확인한 뒤 다시 시도해 주세요."); return false; }
    }
    private void send() {
        if (busy || input == null) return;
        try {
            String draft = input.getText().toString().trim(); if (draft.isEmpty()) { notice("답변을 입력하거나 말하기를 눌러 주세요."); return; }
            JSONArray messages = session.getJSONArray("messages"); if (ConversationState.awaiting(session) || messages.length() >= ConversationState.MAX_MESSAGES) return;
            JSONObject next = new JSONObject(session.toString()); next.getJSONArray("messages").put(new JSONObject().put("role", "user").put("text", draft));
            next.put("draft", "").put("updatedAt", System.currentTimeMillis()); storage.save(next); session = next; input = null;
            ((InputMethodManager) activity.getSystemService(Activity.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(getWindowToken(), 0); request();
        } catch (Exception error) { notice("보내기 전 대화를 저장하지 못했습니다. 다시 시도해 주세요."); }
    }
    private void request() {
        if (busy || session == null) return;
        if (!save()) return;
        busy = true; failure = null; conversation();
        ChatGptClient.ConversationReply callback = (message, error) -> {
            busy = false;
            if (message != null) {
                try {
                    JSONObject next = new JSONObject(session.toString()); next.getJSONArray("messages").put(message); next.put("updatedAt", System.currentTimeMillis());
                    storage.save(next); session = next; hooks.changed();
                    if (attached && resumed && session.optBoolean("autoSpeak")) hooks.speak(message.optString("text"));
                } catch (Exception e) { failure = "답변을 저장하지 못했습니다. 저장 공간을 확인하고 다시 요청해 주세요."; }
            } else failure = error;
            if (attached) conversation();
        };
        if ("gemini".equals(session.optString("provider"))) gemini.converse(session, callback); else chatgpt.converse(session, callback);
    }
    private String providerName() { return session != null && "gemini".equals(session.optString("provider")) ? "Gemini" : "ChatGPT"; }
    void recognized(String value) {
        if (input != null && input.isEnabled()) { input.setText(value); input.setSelection(input.length()); save(); notice("인식한 문장을 확인·수정한 뒤 보내세요."); }
    }
    void message(String value) { notice(value); }
    void pause() { resumed = false; save(); }
    void resume() { resumed = true; }
    boolean isBusy() { return busy; }
    void hide() { save(); attached = false; handler.removeCallbacksAndMessages(null); }
    void showAgain() { attached = true; resumed = true; if (session != null) conversation(); }
    void dispose() { if (attached) save(); attached = false; handler.removeCallbacksAndMessages(null); }
}
