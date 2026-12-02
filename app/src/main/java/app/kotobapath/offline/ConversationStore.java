package app.kotobapath.offline;

import org.json.JSONArray;
import org.json.JSONObject;

/** Uses the existing snapshot transaction and lock, including concurrent WebView saves. */
final class ConversationStore {
    private final ProgressDatabase database;
    ConversationStore(ProgressDatabase database) { this.database = database; }
    JSONArray load() throws Exception {
        synchronized (database) {
            String raw = database.load();
            return ConversationState.history(raw == null ? null : new JSONObject(raw).optJSONArray("conversations"));
        }
    }
    void save(JSONObject session) throws Exception {
        synchronized (database) {
            String raw = database.load();
            if (raw == null) throw new IllegalStateException("먼저 앱의 학습 기록을 저장해 주세요.");
            database.save(ConversationState.upsert(new JSONObject(raw), session).toString());
        }
    }
    String mergeLearning(String learning) throws Exception {
        synchronized (database) {
            String raw = database.load();
            return ConversationState.mergeLearning(new JSONObject(learning), raw == null ? null : new JSONObject(raw)).toString();
        }
    }
    void remove(String id) throws Exception {
        synchronized (database) {
            String raw = database.load(); if (raw == null) return;
            JSONObject state = new JSONObject(raw); JSONArray before = load(), after = new JSONArray();
            for (int i = 0; i < before.length(); i++) if (!id.equals(before.getJSONObject(i).getString("id"))) after.put(before.getJSONObject(i));
            database.save(state.put("conversations", after).toString());
        }
    }
}
