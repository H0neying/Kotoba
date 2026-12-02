package app.kotobapath.offline;

import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.IOException;

/** Accept only complete Responses streams; never turn partial output into saved practice. */
final class ResponseStream {
    static String read(BufferedReader reader) throws Exception {
        String line; int count = 0; StringBuilder text = new StringBuilder(), event = new StringBuilder(); boolean completed = false;
        while ((line = reader.readLine()) != null) {
            if ((count += line.length() + 1) > 2 * 1024 * 1024) throw new IOException("GPT 응답이 너무 큽니다.");
            if (line.startsWith("data:")) event.append(line.substring(5).trim());
            if (!line.isEmpty() || event.length() == 0) continue;
            String data = event.toString(); event.setLength(0);
            if ("[DONE]".equals(data)) break;
            JSONObject value = new JSONObject(data); String type = value.optString("type");
            if ("response.output_text.delta".equals(type)) text.append(value.optString("delta"));
            if ("response.completed".equals(type)) completed = true;
            if ("response.failed".equals(type) || "response.incomplete".equals(type) || "error".equals(type))
                throw new IOException("GPT 응답을 완료하지 못했습니다. 사용 한도와 연결을 확인하고 다시 시도해 주세요.");
        }
        if (!completed || text.length() == 0) throw new IOException("GPT 응답이 중단됐습니다. 다시 시도해 주세요.");
        return text.toString();
    }
}
