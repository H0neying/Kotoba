package app.kotobapath.offline;
import org.junit.Test;
import org.json.JSONObject;
import static org.junit.Assert.*;

public class UpdatePolicyTest {
    private JSONObject metadata() throws Exception {
        return new JSONObject().put("applicationId", "app.kotobapath.offline.debug").put("versionCode", 3).put("versionName", "1.2.0")
            .put("apkUrl", "https://github.com/owner/kotoba/releases/download/v1.2.0/kotoba.apk")
            .put("sha256", "a".repeat(64)).put("size", 1500000);
    }
    @Test public void acceptsOnlyTheConfiguredRepositoryAndApplication() throws Exception {
        assertEquals("H0neying/Kotoba", UpdatePolicy.migratedRepository("H0neying/kotoba-path", "H0neying/Kotoba"));
        assertEquals("custom/repo", UpdatePolicy.migratedRepository("custom/repo", "H0neying/Kotoba"));
        assertEquals("owner/kotoba", UpdatePolicy.repository("https://github.com/owner/kotoba/"));
        UpdatePolicy.validate(metadata(), "owner/kotoba", "app.kotobapath.offline.debug");
        reject(metadata().put("applicationId", "another.app"));
        reject(metadata().put("apkUrl", "https://github.com/attacker/kotoba/releases/download/v1/a.apk"));
        reject(metadata().put("apkUrl", "http://github.com/owner/kotoba/releases/download/v1/a.apk"));
        reject(metadata().put("apkUrl", "https://github.com@attacker.test/owner/kotoba/releases/download/v1/a.apk"));
    }
    @Test public void rejectsMissingIntegrityDataTraversalAndOversizedDownloads() throws Exception {
        reject(metadata().put("sha256", "missing"));reject(metadata().put("size", 0));reject(metadata().put("size", 257 * 1024 * 1024));
        UpdatePolicy.validate(metadata().put("size", 128 * 1024 * 1024), "owner/kotoba", "app.kotobapath.offline.debug");
        reject(metadata().put("apkUrl", "https://github.com/owner/kotoba/releases/download/../a.apk"));
        reject(metadata().put("apkUrl", "https://github.com/owner/kotoba/releases/download/%2e%2e/a.apk"));
        assertFalse(UpdatePolicy.downloadHost("github.com.attacker.test"));assertTrue(UpdatePolicy.downloadHost("release-assets.githubusercontent.com"));
    }
    private void reject(JSONObject value) throws Exception {
        try { UpdatePolicy.validate(value, "owner/kotoba", "app.kotobapath.offline.debug");fail("Unsafe update accepted"); }
        catch (SecurityException expected) { }
    }
}
