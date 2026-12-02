package app.kotobapath.offline;

import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;

/** All remote requests run natively. Never log requests, tokens, or response bodies. */
final class Net {
    static String encode(String value) throws Exception {
        return URLEncoder.encode(value, "UTF-8");
    }
    static HttpsURLConnection connect(String url, String bearer) throws Exception {
        URL address = new URL(url);
        if (!"https".equals(address.getProtocol()) || address.getUserInfo() != null)
            throw new IllegalArgumentException("HTTPS required");
        HttpsURLConnection connection = (HttpsURLConnection) address.openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(90000);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("User-Agent", "Kotoba/" + BuildConfig.VERSION_NAME);
        if (bearer != null) connection.setRequestProperty("Authorization", "Bearer " + bearer);
        return connection;
    }
    static String read(InputStream input, int limit) throws Exception {
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int n;
            while ((n = in.read(buffer)) != -1) {
                if (out.size() + n > limit) throw new java.io.IOException("Response too large");
                out.write(buffer, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
    static JSONObject json(String url, String bearer, String body, boolean form) throws Exception {
        HttpsURLConnection connection = connect(url, bearer);
        try {
            connection.setRequestProperty("Accept", "application/json");
            if (body != null) {
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", form
                    ? "application/x-www-form-urlencoded" : "application/json");
                try (java.io.OutputStream out = connection.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                if (status == 401) throw new java.io.IOException("로그인이 만료됐습니다. 다시 연결해 주세요.");
                if (status == 429) throw new java.io.IOException("ChatGPT 사용 한도에 도달했습니다. 기본 문제로 계속 학습할 수 있습니다.");
                if (status == 403) throw new java.io.IOException("이 계정에서 사용이 허용되지 않았습니다. ChatGPT 사용 권한을 확인하세요.");
                throw new java.io.IOException("서버에 연결하지 못했습니다 (" + status + ").");
            }
            String text = read(connection.getInputStream(), 2 * 1024 * 1024);
            return text.isEmpty() ? new JSONObject() : new JSONObject(text);
        } finally { connection.disconnect(); }
    }
}
