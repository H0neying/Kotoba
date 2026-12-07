package app.kotobapath.offline;
import org.json.*;
import org.junit.Test;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import static org.junit.Assert.*;

public class CodexProtocolTest {
    private String access(String account) throws Exception {
        JSONObject claims = new JSONObject().put("exp", 2000000000L).put("https://api.openai.com/auth",new JSONObject().put("chatgpt_account_id",account).put("chatgpt_plan_type","free"));
        return "synthetic."+Base64.getUrlEncoder().withoutPadding().encodeToString(claims.toString().getBytes(StandardCharsets.UTF_8))+".not-a-signature";
    }
    @Test public void managedLoginIsSeparatedFromLegacyCredentials() throws Exception {
        JSONObject token = CodexProtocol.credentials(new JSONObject().put("tokens",new JSONObject().put("access_token",access("test-account")).put("refresh_token","synthetic-refresh")),null);
        JSONObject external = CodexProtocol.external(token);
        assertEquals("chatgptAuthTokens",external.getString("type")); assertEquals("test-account",external.getString("chatgptAccountId"));
        assertFalse(external.has("refresh_token")); assertFalse(external.toString().contains("synthetic-refresh"));
        JSONObject refreshed = CodexProtocol.credentials(new JSONObject().put("access_token",access("test-account")),token);
        assertEquals("synthetic-refresh",refreshed.getString("refresh_token"));
        try { CodexProtocol.credentials(new JSONObject().put("access_token",access("another-account")),token); fail(); } catch(java.io.IOException expected) { }
    }
    @Test public void ephemeralTutorNeverRequestsWriteAccessOrApproval() throws Exception {
        JSONObject thread = CodexProtocol.thread("/private/empty", "Tutor instructions", "");
        assertEquals("read-only",thread.getString("sandbox")); assertEquals("never",thread.getString("approvalPolicy")); assertTrue(thread.getBoolean("ephemeral")); assertFalse(thread.has("model"));
        assertEquals(4,CodexProtocol.conversationSchema().getJSONArray("required").length());
        assertFalse(CodexProtocol.conversationSchema().getBoolean("additionalProperties"));
        assertTrue(CodexRuntime.config(false).contains("cli_auth_credentials_store = \"ephemeral\""));
        assertTrue(CodexRuntime.config(false).contains("shell_tool = false"));
    }
    @Test public void proxyOnlyAllowsOfficialPublicTlsEndpoints() throws Exception {
        assertTrue(CodexProxy.allowedHost("auth.openai.com")); assertTrue(CodexProxy.allowedHost("chatgpt.com"));
        for(String host:new String[]{"127.0.0.1","example.com","chatgpt.com.evil.test","api.openai.com@evil.test"}) assertFalse(CodexProxy.allowedHost(host));
        for(String address:new String[]{"127.0.0.1","10.0.0.1","192.168.0.1","169.254.169.254","::1","fc00::1","100.64.0.1"}) assertFalse(CodexProxy.publicAddress(InetAddress.getByName(address)));
        assertTrue(CodexProxy.publicAddress(InetAddress.getByName("8.8.8.8")));
    }
    @Test public void serverErrorsCannotEchoCredentialsOrPrompts() {
        for(String raw:new String[]{"secret=synthetic-secret", "401 synthetic-secret", "403 policy synthetic-secret", "429 synthetic-secret", "model synthetic-secret"}) assertFalse(CodexProtocol.failure(raw).contains("synthetic-secret"));
    }
}
