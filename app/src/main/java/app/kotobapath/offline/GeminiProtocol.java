package app.kotobapath.offline;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;

/** Pure request/response contract; no credentials in request bodies or saved conversations. */
final class GeminiProtocol {
    static final String MODEL = "gemini-3.1-flash-lite";
    static final String BASE = "https://generativelanguage.googleapis.com/v1beta/models/" + MODEL;
    static final int MAX_KEY_LENGTH = 8192;
    static String normalizeKey(String pasted) {
        if (pasted == null || pasted.length() > MAX_KEY_LENGTH * 4) return "";
        StringBuilder compact = new StringBuilder();
        for (int i = 0; i < pasted.length(); i++) {
            char c = pasted.charAt(i);
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)
                    || c == '\u200b' || c == '\u200c' || c == '\u200d' || c == '\u2060' || c == '\ufeff') continue;
            compact.append(c);
        }
        String value = compact.toString();
        if (value.regionMatches(true, 0, "x-goog-api-key:", 0, 15)) value = value.substring(15);
        if (value.length() >= 2) {
            char first = value.charAt(0), last = value.charAt(value.length() - 1);
            if (first == '"' && last == '"' || first == '\'' && last == '\'' || first == '`' && last == '`'
                    || first == '\u201c' && last == '\u201d' || first == '\u2018' && last == '\u2019')
                value = value.substring(1, value.length() - 1);
        }
        return value;
    }
    static boolean isHeaderSafeKey(String key) {
        // API keys are opaque. Google decides validity; this only protects the HTTP header.
        if (key == null || key.isEmpty() || key.length() > MAX_KEY_LENGTH) return false;
        for (int i = 0; i < key.length(); i++) if (key.charAt(i) < 0x21 || key.charAt(i) > 0x7e) return false;
        // A downloaded service-account file, PEM key or URL is not an API key value.
        return !key.startsWith("{") && !key.startsWith("[") && !key.startsWith("-----BEGIN")
            && !key.startsWith("https://") && !key.startsWith("http://");
    }
    static JSONObject request(JSONObject session) throws Exception {
        JSONObject source = ConversationState.request(session); JSONArray contents = new JSONArray(), input = source.getJSONArray("input");
        for (int i = 0; i < input.length(); i++) {
            JSONObject item = input.getJSONObject(i);
            contents.put(new JSONObject().put("role", "assistant".equals(item.getString("role")) ? "model" : "user")
                .put("parts", new JSONArray().put(new JSONObject().put("text", item.getString("content")))));
        }
        return new JSONObject().put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", source.getString("instructions")))))
            .put("contents", contents).put("generationConfig", new JSONObject().put("responseMimeType", "application/json").put("maxOutputTokens", 2048));
    }
    static JSONObject reply(JSONObject raw) throws Exception {
        String block = raw.optJSONObject("promptFeedback") == null ? "" : raw.getJSONObject("promptFeedback").optString("blockReason");
        if (!block.isEmpty() && !"BLOCK_REASON_UNSPECIFIED".equals(block))
            throw new IOException("Gemini가 이번 요청에 답변하지 않았습니다. 문장을 바꿔 다시 시도해 주세요.");
        JSONArray candidates = raw.optJSONArray("candidates");
        if (candidates == null || candidates.length() != 1) throw new IOException("Gemini 응답을 확인하지 못했습니다. 다시 시도해 주세요.");
        JSONObject candidate = candidates.getJSONObject(0);
        if (!"STOP".equals(candidate.optString("finishReason"))) throw new IOException("Gemini 응답이 끝나지 않았거나 제한됐습니다. 완료된 답변만 저장합니다.");
        JSONArray parts = candidate.getJSONObject("content").getJSONArray("parts"); StringBuilder text = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) if (!parts.getJSONObject(i).optBoolean("thought")) text.append(parts.getJSONObject(i).optString("text"));
        String output = text.toString().trim();
        if (output.startsWith("```json\n") && output.endsWith("\n```")) output = output.substring(8, output.length() - 4);
        try { return ConversationState.assistant(output); }
        catch (Exception error) { throw new IOException("Gemini 답변 형식이 올바르지 않습니다. 다시 시도해 주세요."); }
    }
    static String error(int status) {
        if (status == 503) return "Gemini 서버가 일시적으로 혼잡하거나 점검 중입니다 (503). 잠시 기다리며 두 번 더 시도했지만 응답이 없습니다. 등록한 키는 유지됩니다. 조금 뒤 재시도하거나 ChatGPT로 새 연습을 시작하세요.";
        if (status == 400 || status == 401) return "Google 키 확인 실패 (HTTP " + status + "). AI Studio의 키 이름·프로젝트 ID가 아닌 실제 API 키 값을 복사했는지, 키가 만료·폐기되지 않았는지 확인하세요.";
        if (status == 403) return "이 Gemini 키·프로젝트·지역에서 사용이 허용되지 않았습니다. API 권한과 개인 Google 계정을 확인하세요.";
        if (status == 404) return "현재 프로젝트에서 회화 모델을 사용할 수 없습니다. 앱 업데이트와 AI Studio 모델 지원을 확인하세요.";
        if (status == 429) return "Gemini 무료 제공량 또는 요청 한도에 도달했습니다. AI Studio에서 한도를 확인하고 나중에 다시 시도하세요. 자동 결제 전환은 하지 않습니다.";
        return "Gemini에 연결하지 못했습니다 (" + status + "). 잠시 후 다시 시도해 주세요.";
    }
    static long retryDelay(int status, int retries) {
        // Retry only an explicit unavailable response, never a partial/completed generation.
        return status == 503 && retries < 2 ? (1000L << retries) : -1;
    }
}
