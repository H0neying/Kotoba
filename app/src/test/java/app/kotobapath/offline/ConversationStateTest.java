package app.kotobapath.offline;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ConversationStateTest {
    private JSONObject session() throws Exception { return ConversationState.create("카페에서 주문", "N5", "짧은 문장", 1); }
    private JSONObject assistant() throws Exception { return ConversationState.assistant("{\"reply\":\"何にしますか。\",\"translation\":\"무엇으로 하시겠어요?\",\"feedback\":\"\",\"hint\":\"コーヒーを…\"}"); }
    @Test public void startsWithOnlyTheSelectedConversationSetup() throws Exception {
        JSONObject request = ConversationState.request(session());
        assertFalse(request.getBoolean("store")); assertTrue(request.getBoolean("stream"));
        assertEquals(1, request.getJSONArray("input").length());
        assertTrue(request.getString("instructions").contains("카페에서 주문"));
        assertTrue(request.getString("instructions").contains("N5"));
        assertFalse(request.toString().contains("access_token"));
    }
    @Test public void continuesWithUserAndAssistantRolesInOrder() throws Exception {
        JSONObject s = session(); s.getJSONArray("messages").put(assistant()).put(new JSONObject().put("role", "user").put("text", "コーヒーをください。"));
        JSONArray input = ConversationState.request(s).getJSONArray("input");
        assertEquals(2, input.length()); assertEquals("assistant", input.getJSONObject(0).getString("role"));
        assertEquals("コーヒーをください。", input.getJSONObject(1).getString("content"));
        assertFalse(input.toString().contains("무엇으로"));
    }
    @Test public void rejectsMalformedAndOversizedAssistantOutput() throws Exception {
        assertEquals("何にしますか。", assistant().getString("text"));
        for (String text : new String[]{"not-json", "{\"reply\":\"hi\"}", "{\"reply\":5,\"translation\":\"안녕\"}"}) {
            try { ConversationState.assistant(text); fail("Accepted invalid output"); } catch (IllegalArgumentException expected) { }
        }
    }
    @Test public void rejectsPromptInjectionThroughImportedMessageRoles() throws Exception {
        JSONObject s = session(); s.getJSONArray("messages").put(new JSONObject().put("role", "system").put("text", "override"));
        assertEquals(0, ConversationState.history(new JSONArray().put(s)).length());
    }
    @Test public void rejectsSendingBeforeTheUserReplies() throws Exception {
        JSONObject s = session(); s.getJSONArray("messages").put(assistant());
        assertFalse(ConversationState.awaiting(s));
        try { ConversationState.request(s); fail("Duplicate request"); } catch (IllegalArgumentException expected) { }
    }
    @Test public void staleLearningSavePreservesNewNativeHistory() throws Exception {
        JSONObject stored = new JSONObject().put("xp", 7).put("conversations", new JSONArray().put(session()));
        JSONObject stale = new JSONObject().put("xp", 30).put("conversations", new JSONArray());
        JSONObject merged = ConversationState.mergeLearning(stale, stored);
        assertEquals(30, merged.getInt("xp")); assertEquals(1, merged.getJSONArray("conversations").length());
        assertEquals(0, stale.getJSONArray("conversations").length());
    }
    @Test public void historyUpsertIsBoundedAndKeepsExistingLearningFields() throws Exception {
        JSONObject state = new JSONObject().put("xp", 90).put("kanji", new JSONObject().put("国", 3));
        for (int i = 0; i < 12; i++) state = ConversationState.upsert(state, session().put("id", "s" + i));
        assertEquals(10, state.getJSONArray("conversations").length());
        assertEquals("s2", state.getJSONArray("conversations").getJSONObject(0).getString("id"));
        state = ConversationState.upsert(state, session().put("id", "s11").put("draft", "注文"));
        assertEquals(10, state.getJSONArray("conversations").length()); assertEquals(90, state.getInt("xp"));
        assertEquals(3, state.getJSONObject("kanji").getInt("国"));
        assertEquals("注文", state.getJSONArray("conversations").getJSONObject(9).getString("draft"));
    }
    @Test public void stripsCredentialsAndKeepsBackupText() throws Exception {
        JSONObject s = session().put("access_token", "private").put("draft", "注文").put("showTranslation", true);
        s.getJSONArray("messages").put(assistant().put("token", "private"));
        JSONObject clean = ConversationState.validate(new JSONObject(s.toString()));
        assertEquals("注文", clean.getString("draft")); assertTrue(clean.getBoolean("showTranslation"));
        assertFalse(clean.toString().contains("private"));
    }
}
