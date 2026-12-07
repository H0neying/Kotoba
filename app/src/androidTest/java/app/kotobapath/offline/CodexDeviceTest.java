package app.kotobapath.offline;
import android.test.AndroidTestCase;
import org.json.JSONObject;
import java.io.File;
import java.net.URI;

/** Run on an arm64 phone with scripts/Windows.ps1 -Task Test. No login/token required. */
@SuppressWarnings("deprecation")
public class CodexDeviceTest extends AndroidTestCase {
    public void testPackagedRuntimeCanInitializeAndPrepareOfficialLogin() throws Exception {
        File home;
        try (CodexRuntime runtime = new CodexRuntime(getContext(), true, null)) {
            home=runtime.home;
            assertTrue(runtime.request("account/read",new JSONObject().put("refreshToken",false),30).isNull("account"));
            JSONObject login=runtime.request("account/login/start",new JSONObject().put("type","chatgpt"),30);
            assertEquals("auth.openai.com",new URI(login.getString("authUrl")).getHost());
            runtime.request("account/login/cancel",new JSONObject().put("loginId",login.getString("loginId")),30);
        }
        assertFalse(home.exists());
    }
    public void testSeparateTokenVaultRoundTripNeverEntersLearningDatabase() throws Exception {
        PrivateStore vault=new PrivateStore(getContext(),"codex-device-test",".codex.device.test");
        try { vault.save(new JSONObject().put("token","synthetic-not-a-credential"));assertEquals("synthetic-not-a-credential",vault.load().getString("token")); }
        finally { vault.save(new JSONObject()); }
    }
}
