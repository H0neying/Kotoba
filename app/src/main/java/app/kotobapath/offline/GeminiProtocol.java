package app.kotobapath.offline;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;

/** Pure request/response contract; no credentials in request bodies or saved conversations. */
final class GeminiProtocol {
    static final String MODEL = "gemini-3.1-flash-lite";
    static final String BASE = "https://generativelanguage.googleapis.com/v1beta/models/" + MODEL;
    static boolean validKey(String key) { return key != null && key.matches("[A-Za-z0-9_-]{20,256}"); }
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
        if (status == 400 || status == 401) return "Gemini API 키가 올바르지 않거나 요청이 허용되지 않았습니다. AI Studio에서 키와 프로젝트를 확인하세요.";
        if (status == 403) return "이 Gemini 키·프로젝트·지역에서 사용이 허용되지 않았습니다. API 권한과 개인 Google 계정을 확인하세요.";
        if (status == 404) return "현재 프로젝트에서 회화 모델을 사용할 수 없습니다. 앱 업데이트와 AI Studio 모델 지원을 확인하세요.";
        if (status == 429) return "Gemini 무료 제공량 또는 요청 한도에 도달했습니다. AI Studio에서 한도를 확인하고 나중에 다시 시도하세요. 자동 결제 전환은 하지 않습니다.";
        return "Gemini에 연결하지 못했습니다 (" + status + "). 잠시 후 다시 시도해 주세요.";
    }
}
