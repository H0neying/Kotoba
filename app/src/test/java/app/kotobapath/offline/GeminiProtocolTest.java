package app.kotobapath.offline;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.*;

public final class GeminiProtocolTest {
    private JSONObject session() throws Exception { return ConversationState.create("カフェ", "N5", "한국어 교정", 1).put("provider", "gemini"); }
    private JSONObject response(String reason) throws Exception {
        String text = "{\"reply\":\"何にしますか。\",\"translation\":\"무엇으로 하시겠어요?\",\"feedback\":\"\",\"hint\":\"コーヒーを…\"}";
        return new JSONObject().put("candidates", new JSONArray().put(new JSONObject().put("finishReason", reason)
            .put("content", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", text))))));
    }
    @Test public void sendsOnlySelectedConversationWithoutCredentials() throws Exception {
        JSONObject s = session(), request = GeminiProtocol.request(s);
        assertEquals("user", request.getJSONArray("contents").getJSONObject(0).getString("role"));
        assertTrue(request.getJSONObject("systemInstruction").toString().contains("한국어 교정"));
        assertEquals("application/json", request.getJSONObject("generationConfig").getString("responseMimeType"));
        assertFalse(request.toString().contains("apiKey")); assertFalse(request.has("tools"));
    }
    @Test public void mapsAssistantHistoryToModelRole() throws Exception {
        JSONObject s = session(); s.getJSONArray("messages").put(GeminiProtocol.reply(response("STOP"))).put(new JSONObject().put("role", "user").put("text", "コーヒーをください。"));
        JSONArray input = GeminiProtocol.request(s).getJSONArray("contents");
        assertEquals(2, input.length()); assertEquals("model", input.getJSONObject(0).getString("role"));
        assertEquals("user", input.getJSONObject(1).getString("role"));
        assertFalse(input.toString().contains("무엇으로"));
    }
    @Test public void acceptsOnlyFinishedValidAnswers() throws Exception {
        assertEquals("何にしますか。", GeminiProtocol.reply(response("STOP")).getString("text"));
        assertEquals("何にしますか。", GeminiProtocol.reply(response("STOP").put("promptFeedback", new JSONObject().put("blockReason", "BLOCK_REASON_UNSPECIFIED"))).getString("text"));
        for (String reason : new String[]{"MAX_TOKENS", "SAFETY", "", "OTHER"}) {
            try { GeminiProtocol.reply(response(reason)); fail("Partial response accepted"); } catch (IOException expected) { }
        }
    }
    @Test public void rejectsBlockedMissingAndMalformedAnswers() throws Exception {
        for (JSONObject value : new JSONObject[]{new JSONObject(), new JSONObject().put("promptFeedback", new JSONObject().put("blockReason", "SAFETY")),
                new JSONObject().put("candidates", new JSONArray().put(new JSONObject().put("finishReason", "STOP").put("content", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", "invalid"))))))}) {
            try { GeminiProtocol.reply(value); fail("Invalid response accepted"); } catch (IOException expected) { }
        }
    }
    @Test public void backupPreservesProviderButExcludesSecrets() throws Exception {
        JSONObject clean = ConversationState.validate(session().put("apiKey", "private"));
        assertEquals("gemini", clean.getString("provider")); assertFalse(clean.toString().contains("private"));
        JSONObject old = session(); old.remove("provider"); assertEquals("chatgpt", ConversationState.validate(old).getString("provider"));
    }
    @Test public void errorsExplainQuotasAndPolicyWithoutRawServerContent() {
        assertTrue(GeminiProtocol.error(429).contains("한도")); assertTrue(GeminiProtocol.error(403).contains("권한"));
        assertFalse(GeminiProtocol.validKey("short")); assertFalse(GeminiProtocol.validKey("a\nb")); assertTrue(GeminiProtocol.validKey("synthetic_test_value_1234567890"));
    }
}
