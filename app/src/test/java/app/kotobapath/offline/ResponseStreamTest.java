package app.kotobapath.offline;

import java.io.BufferedReader;
import java.io.StringReader;
import java.io.IOException;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ResponseStreamTest {
    private String event(String type, String delta) throws Exception { return "event: " + type + "\ndata: " + new JSONObject().put("type", type).put("delta", delta) + "\n\n"; }
    private String read(String text) throws Exception { return ResponseStream.read(new BufferedReader(new StringReader(text))); }
    @Test public void joinsJapaneseDeltasOnlyAfterCompletion() throws Exception {
        assertEquals("こんにちは。", read(": keepalive\n\n" + event("response.output_text.delta", "こんに") + event("response.output_text.delta", "ちは。") + event("response.completed", "") + "data: [DONE]\n\n"));
    }
    @Test public void refusesPartialTextAndDoneWithoutCompletion() throws Exception {
        for (String end : new String[]{"", "data: [DONE]\n\n"}) {
            try { read(event("response.output_text.delta", "partial") + end); fail("Partial output accepted"); } catch (IOException expected) { }
        }
    }
    @Test public void refusesUsageErrorsAfterTextHasStarted() throws Exception {
        for (String type : new String[]{"response.failed", "response.incomplete", "error"}) {
            try { read(event("response.output_text.delta", "partial") + event(type, "")); fail("Failure accepted"); } catch (IOException expected) { }
        }
    }
    @Test public void refusesEmptyCompletedResponses() throws Exception {
        try { read(event("response.completed", "")); fail("Empty output accepted"); } catch (IOException expected) { }
    }
}
