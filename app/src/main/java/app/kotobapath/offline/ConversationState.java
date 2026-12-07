package app.kotobapath.offline;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Arrays;
import java.util.UUID;

/** Bounded, credential-free conversation data shared by SQLite, backup and inference. */
final class ConversationState {
    static final int MAX_SESSIONS = 10, MAX_MESSAGES = 31, MAX_INPUT = 600;
    static final String[] LEVELS = {"입문", "N5", "N4", "N3", "N2", "N1"};
    static final String[] SCENES = {"카페에서 주문하기", "여행·길 묻기", "쇼핑하기", "일상과 취미", "직장·비즈니스", "자유 회화"};

    private static String string(JSONObject value, String key, int max, boolean required) throws Exception {
        Object raw = value.opt(key);
        if (raw == null && !required) return "";
        if (!(raw instanceof String)) throw new IllegalArgumentException("대화 형식이 올바르지 않습니다.");
        String text = ((String) raw).trim();
        if (text.length() > max || required && text.isEmpty()) throw new IllegalArgumentException("대화 내용의 길이를 확인해 주세요.");
        return text;
    }
    static JSONObject create(String scene, String level, String guide, long now) throws Exception {
        return validate(new JSONObject().put("id", UUID.randomUUID().toString()).put("scene", scene)
            .put("level", level).put("guide", guide).put("at", now).put("updatedAt", now)
            .put("draft", "").put("showTranslation", false).put("autoSpeak", false).put("messages", new JSONArray()));
    }
    static JSONObject validate(JSONObject raw) throws Exception {
        String id = string(raw, "id", 64, true), level = string(raw, "level", 8, true);
        if (!id.matches("[A-Za-z0-9_-]{1,64}") || !Arrays.asList(LEVELS).contains(level)
                || raw.optLong("at", -1) < 0 || raw.optLong("updatedAt", -1) < 0)
            throw new IllegalArgumentException("지원하는 대화 기록이 아닙니다.");
        JSONArray messages = raw.getJSONArray("messages"), clean = new JSONArray();
        if (messages.length() > MAX_MESSAGES) throw new IllegalArgumentException("대화가 너무 깁니다. 새 연습을 시작하세요.");
        for (int i = 0; i < messages.length(); i++) {
            JSONObject message = messages.getJSONObject(i);
            String role = string(message, "role", 9, true);
            if (!(i % 2 == 0 ? "assistant" : "user").equals(role)) throw new IllegalArgumentException("대화 순서가 올바르지 않습니다.");
            JSONObject item = new JSONObject().put("role", role).put("text", string(message, "text", "user".equals(role) ? MAX_INPUT : 1200, true));
            if ("assistant".equals(role)) item.put("translation", string(message, "translation", 1200, false))
                .put("feedback", string(message, "feedback", 1000, false)).put("hint", string(message, "hint", 500, false));
            clean.put(item);
        }
        String provider = raw.optString("provider", "chatgpt");
        if (!"gemini".equals(provider) && !"chatgpt".equals(provider)) throw new IllegalArgumentException("지원하는 회화 연결이 아닙니다.");
        return new JSONObject().put("id", id).put("scene", string(raw, "scene", 160, true)).put("level", level).put("provider", provider)
            .put("guide", string(raw, "guide", 1200, false)).put("at", raw.getLong("at")).put("updatedAt", raw.getLong("updatedAt"))
            .put("draft", string(raw, "draft", MAX_INPUT, false)).put("showTranslation", raw.optBoolean("showTranslation"))
            .put("autoSpeak", raw.optBoolean("autoSpeak")).put("messages", clean);
    }
    static JSONArray history(JSONArray raw) {
        JSONArray clean = new JSONArray(); java.util.Set<String> ids = new java.util.HashSet<>();
        if (raw == null) return clean;
        for (int i = Math.max(0, raw.length() - MAX_SESSIONS); i < raw.length(); i++) {
            try { JSONObject s = validate(raw.getJSONObject(i)); if (ids.add(s.getString("id"))) clean.put(s); }
            catch (Exception ignored) { /* One invalid imported conversation must not erase learning progress. */ }
        }
        return clean;
    }
    static JSONObject assistant(String output) throws Exception {
        try {
            JSONObject raw = new JSONObject(output);
            return new JSONObject().put("role", "assistant").put("text", string(raw, "reply", 1200, true))
                .put("translation", string(raw, "translation", 1200, true)).put("feedback", string(raw, "feedback", 1000, false))
                .put("hint", string(raw, "hint", 500, false));
        } catch (Exception error) { throw new IllegalArgumentException("GPT 답변 형식을 확인하지 못했습니다. 다시 시도해 주세요."); }
    }
    static boolean awaiting(JSONObject session) throws Exception {
        JSONArray messages = session.getJSONArray("messages");
        return messages.length() == 0 || "user".equals(messages.getJSONObject(messages.length() - 1).getString("role"));
    }
    static JSONObject request(JSONObject raw) throws Exception {
        JSONObject session = validate(raw); JSONArray messages = session.getJSONArray("messages"), input = new JSONArray();
        if (!awaiting(session)) throw new IllegalArgumentException("먼저 일본어로 답변해 주세요.");
        String instructions = "You are a friendly Japanese conversation partner and tutor for a Korean learner. "
            + "Keep the roleplay natural, at the learner's level. Use short Japanese turns and ask ONE question, then wait. "
            + "Accept natural alternative answers. Explain at most one important error in Korean in feedback; otherwise keep feedback empty. "
            + "After every five learner replies briefly review three useful expressions in feedback, then continue. "
            + "Never judge pronunciation or assign JLPT proficiency from text. Do not claim to access ChatGPT chat history or custom GPTs. "
            + "Return ONLY valid JSON with string fields: reply (Japanese), translation (Korean translation), feedback (Korean correction or review), "
            + "hint (short Japanese answer starter and Korean hint). No markdown fences, no tools. "
            + "Practice setup: " + new JSONObject().put("scene", session.getString("scene")).put("level", session.getString("level"))
                .put("learnerGuidance", session.getString("guide"));
        if (messages.length() == 0) input.put(new JSONObject().put("role", "user").put("content", "이 상황의 역할을 정하고 첫 일본어 질문으로 시작해 주세요."));
        for (int i = 0; i < messages.length(); i++) {
            JSONObject message = messages.getJSONObject(i);
            input.put(new JSONObject().put("role", message.getString("role")).put("content", message.getString("text")));
        }
        return new JSONObject().put("store", false).put("stream", true).put("instructions", instructions).put("input", input);
    }
    static JSONObject mergeLearning(JSONObject learning, JSONObject stored) throws Exception {
        // A delayed WebView save must never overwrite a newer native conversation.
        return new JSONObject(learning.toString()).put("conversations", history(stored == null ? null : stored.optJSONArray("conversations")));
    }
    static JSONObject upsert(JSONObject state, JSONObject raw) throws Exception {
        JSONObject session = validate(raw); JSONArray before = history(state.optJSONArray("conversations")), after = new JSONArray();
        for (int i = 0; i < before.length(); i++) if (!before.getJSONObject(i).getString("id").equals(session.getString("id"))) after.put(before.getJSONObject(i));
        after.put(session); return new JSONObject(state.toString()).put("conversations", history(after));
    }
}
