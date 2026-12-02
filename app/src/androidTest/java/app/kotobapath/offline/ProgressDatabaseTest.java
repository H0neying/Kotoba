package app.kotobapath.offline;

import android.test.AndroidTestCase;
import org.json.JSONObject;

/** Run on an emulator/device with TEST-DEVICE.cmd; not a simulated SQLite substitute. */
@SuppressWarnings("deprecation")
public final class ProgressDatabaseTest extends AndroidTestCase {
    private static final String NAME = "test-progress.db";
    private ProgressDatabase database;
    @Override protected void setUp() throws Exception {
        super.setUp(); getContext().deleteDatabase(NAME);
        database = new ProgressDatabase(getContext(), NAME);
    }
    @Override protected void tearDown() throws Exception {
        database.close(); getContext().deleteDatabase(NAME); super.tearDown();
    }
    private String state(int xp) throws Exception {
        return new JSONObject("{\"schema\":1,\"level\":\"N5\",\"completed\":{},\"reviews\":{},\"kanji\":{},\"sessions\":[]}")
            .put("xp", xp).toString();
    }
    public void testProgressSurvivesDatabaseReopen() throws Exception {
        assertNull(database.load()); database.save(state(30)); database.close();
        database = new ProgressDatabase(getContext(), NAME);
        assertEquals(30, new JSONObject(database.load()).getInt("xp"));
    }
    public void testInvalidImportDoesNotReplaceProgress() throws Exception {
        database.save(state(60));
        try { database.save("{\"schema\":2}"); fail("Invalid state accepted"); }
        catch (IllegalArgumentException expected) { /* expected */ }
        assertEquals(60, new JSONObject(database.load()).getInt("xp"));
    }
    public void testHistoryIsBoundedAndLatestStateWins() throws Exception {
        for (int i = 0; i < 20; i++) database.save(state(i));
        assertEquals(19, new JSONObject(database.load()).getInt("xp"));
        try (android.database.Cursor result = database.getReadableDatabase().rawQuery("SELECT count(*) FROM snapshots", null)) {
            assertTrue(result.moveToFirst()); assertEquals(5, result.getInt(0));
        }
    }
    public void testExplicitResetRemovesOldSnapshots() throws Exception {
        database.save(state(500)); database.reset(state(0));
        assertEquals(0, new JSONObject(database.load()).getInt("xp"));
        try (android.database.Cursor result = database.getReadableDatabase().rawQuery("SELECT count(*) FROM snapshots", null)) {
            assertTrue(result.moveToFirst()); assertEquals(1, result.getInt(0));
        }
    }
    public void testNativeConversationSurvivesLearningSaveReopenAndBackupRestore() throws Exception {
        database.save(state(30)); ConversationStore conversations = new ConversationStore(database);
        JSONObject session = ConversationState.create("카페", "N5", "짧게", 1).put("draft", "コーヒー");
        conversations.save(session);
        synchronized (database) { database.save(conversations.mergeLearning(state(60))); }
        assertEquals(60, new JSONObject(database.load()).getInt("xp"));
        String backup = database.load(); database.close(); database = new ProgressDatabase(getContext(), NAME);
        conversations = new ConversationStore(database); assertEquals("コーヒー", conversations.load().getJSONObject(0).getString("draft"));
        conversations.remove(session.getString("id")); assertEquals(0, conversations.load().length());
        database.save(backup); assertEquals(1, conversations.load().length());
        database.reset(state(0)); assertEquals(0, conversations.load().length());
    }
}
