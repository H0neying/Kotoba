package app.kotobapath.offline;

import org.json.JSONObject;
import java.net.URI;

final class UpdatePolicy {
    static String migratedRepository(String selected, String bundled) {
        return "H0neying/kotoba-path".equalsIgnoreCase(selected) && "H0neying/Kotoba".equals(bundled)
            ? bundled : selected;
    }
    static String repository(String input) {
        String value = input.trim().replaceFirst("^https://github\\.com/", "").replaceFirst("/+$", "");
        if (!value.matches("[A-Za-z0-9][A-Za-z0-9-]{0,38}/[A-Za-z0-9_.-]{1,100}")
                || value.endsWith("/.") || value.endsWith("/.."))
            throw new IllegalArgumentException("GitHub 저장소 주소 또는 계정명/저장소명을 입력하세요.");
        return value;
    }
    static boolean downloadHost(String host) {
        return "github.com".equals(host) || "release-assets.githubusercontent.com".equals(host)
            || "objects.githubusercontent.com".equals(host) || "github-releases.githubusercontent.com".equals(host);
    }
    static void validate(JSONObject value, String repository, String applicationId) throws Exception {
        if (!applicationId.equals(value.getString("applicationId"))
                || value.getInt("versionCode") <= 0 || value.getString("versionName").length() > 60
                || !value.getString("sha256").matches("[a-fA-F0-9]{64}")
                || value.getLong("size") < 1 || value.getLong("size") > 100 * 1024 * 1024)
            throw new SecurityException("업데이트 정보를 확인하지 못했습니다.");
        URI url = new URI(value.getString("apkUrl"));
        if (!"https".equals(url.getScheme()) || !"github.com".equals(url.getHost()) || url.getPort() != -1
                || url.getUserInfo() != null || url.getQuery() != null || url.getFragment() != null
                || !url.getRawPath().startsWith("/" + repository + "/releases/download/")
                || !url.getPath().endsWith(".apk") || !url.normalize().equals(url) || url.getRawPath().contains("%"))
            throw new SecurityException("올바른 GitHub APK 주소가 아닙니다.");
    }
}
