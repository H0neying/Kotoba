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
        assertFalse(GeminiProtocol.isHeaderSafeKey("")); assertFalse(GeminiProtocol.isHeaderSafeKey("a\nb")); assertTrue(GeminiProtocol.isHeaderSafeKey("synthetic_test_value_1234567890"));
        assertTrue(GeminiProtocol.error(400).contains("HTTP 400"));
    }
    @Test public void opaqueKeysAreNotRestrictedToOldLengthOrAlphabet() {
        String synthetic = "synthetic.not-a-real-key+segment/with=padding:" + "a".repeat(1024);
        assertTrue(GeminiProtocol.isHeaderSafeKey(synthetic));
        assertTrue(GeminiProtocol.isHeaderSafeKey("short")); // Only Google may determine credential validity.
        assertEquals(synthetic, GeminiProtocol.normalizeKey(synthetic));
    }
    @Test public void pastedWhitespaceInvisibleMarksAndQuotesAreRemoved() {
        String synthetic = "synthetic.not_a_real_key/with+padding==";
        assertEquals(synthetic, GeminiProtocol.normalizeKey(" \ufeff\u201csynthetic.not_a_real_\n\u00a0key/with+padding==\u200b\u201d\u2060 "));
        assertEquals(synthetic, GeminiProtocol.normalizeKey("'" + synthetic + "'"));
        assertEquals(synthetic, GeminiProtocol.normalizeKey("X-Goog-Api-Key: \"" + synthetic + "\""));
    }
    @Test public void transportControlsAndWrongCredentialContainersAreRejected() {
        for (String value : new String[]{null, "", "abc\r\nInjected:value", "abc\u0000def", "キー", "{\"private_key\":\"synthetic\"}", "[synthetic]", "-----BEGINPRIVATEKEY-----", "https://example.test/key", "a".repeat(GeminiProtocol.MAX_KEY_LENGTH+1)})
            assertFalse(GeminiProtocol.isHeaderSafeKey(value));
        assertTrue(GeminiProtocol.isHeaderSafeKey("a".repeat(GeminiProtocol.MAX_KEY_LENGTH)));
    }
    @Test public void onlyExplicit503IsRetriedTwiceWithoutChangingKeys() {
        assertEquals(1000, GeminiProtocol.retryDelay(503, 0));
        assertEquals(2000, GeminiProtocol.retryDelay(503, 1));
        assertEquals(-1, GeminiProtocol.retryDelay(503, 2));
        for (int code : new int[]{200,400,401,403,404,429,500}) assertEquals(-1, GeminiProtocol.retryDelay(code, 0));
        assertTrue(GeminiProtocol.error(503).contains("키는 유지"));
    }
}
