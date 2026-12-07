package app.kotobapath.offline;

import org.junit.Test;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import static org.junit.Assert.*;

public class AuthProtocolTest {
    private static String encode(byte[] bytes) { return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }
    private static String encode(String text) { return encode(text.getBytes(StandardCharsets.UTF_8)); }
    @Test public void rfc7636ChallengeAndConstantTimeState() throws Exception {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", AuthProtocol.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"));
        assertTrue(AuthProtocol.equal("state", "state"));assertFalse(AuthProtocol.equal("state", "wrong"));assertFalse(AuthProtocol.equal("state", null));
        assertEquals(43, AuthProtocol.random().length());
    }
    @Test public void identityRequiresAValidSignatureAndMatchingClaims() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA"); generator.initialize(2048); KeyPair pair = generator.generateKeyPair();
        RSAPublicKey publicKey = (RSAPublicKey) pair.getPublic();
        JSONObject keys = new JSONObject().put("keys", new JSONArray().put(new JSONObject().put("kid", "test").put("kty", "RSA")
            .put("n", encode(unsigned(publicKey.getModulus().toByteArray()))).put("e", encode(unsigned(publicKey.getPublicExponent().toByteArray())))));
        JSONObject claims = new JSONObject().put("iss", AuthProtocol.ISSUER).put("aud", "oaiapp_test").put("nonce", "nonce").put("sub", "account-a").put("iat", 900).put("exp", 1100);
        String token = sign(pair, claims);
        assertEquals("account-a", AuthProtocol.verify(token, keys, "oaiapp_test", "nonce", 1000).getString("sub"));
        reject(() -> AuthProtocol.verify(token, keys, "other-client", "nonce", 1000));
        reject(() -> AuthProtocol.verify(token, keys, "oaiapp_test", "other-nonce", 1000));
        reject(() -> AuthProtocol.verify(token, keys, "oaiapp_test", "nonce", 1200));
        reject(() -> AuthProtocol.verify(sign(pair, new JSONObject(claims.toString()).put("iss", "https://attacker.test")), keys, "oaiapp_test", "nonce", 1000));
        String[] parts = token.split("\\.");
        reject(() -> AuthProtocol.verify(parts[0] + "." + encode(new JSONObject(claims.toString()).put("sub", "account-b").toString()) + "." + parts[2], keys, "oaiapp_test", "nonce", 1000));
    }
    @Test public void identityOnlyLoginDoesNotEnableInference() throws Exception {
        assertFalse(AuthProtocol.sharing(new JSONObject().put("scope", "openid profile email").put("access_token", "test-token")));
        assertTrue(AuthProtocol.sharing(new JSONObject().put("scope", "openid resource.invoke chatgpt.tokens.use.direct").put("access_token", "test-token")));
        assertFalse(AuthProtocol.sharing(new JSONObject().put("scope", "resource.invoke chatgpt.tokens.use.direct")));
    }
    private static byte[] unsigned(byte[] value) { return value[0] == 0 ? java.util.Arrays.copyOfRange(value, 1, value.length) : value; }
    @Test public void delegatedPolicyErrorsExplainWorkspaceRestrictionWithoutSuggestingBypass() {
        assertTrue(AuthProtocol.loginFailure("3p_delegated_access_policy_denied").contains("관리자"));
        assertTrue(AuthProtocol.loginFailure("subscription_sharing_user_not_eligible").contains("Gemini"));
        assertTrue(AuthProtocol.loginFailure("access_denied").contains("취소"));
    }
    private static String sign(KeyPair pair, JSONObject claims) throws Exception {
        String input = encode("{\"alg\":\"RS256\",\"kid\":\"test\"}") + "." + encode(claims.toString());
        Signature signer = Signature.getInstance("SHA256withRSA");signer.initSign(pair.getPrivate());signer.update(input.getBytes(StandardCharsets.US_ASCII));
        return input + "." + encode(signer.sign());
    }
    interface Check { void run() throws Exception; }
    private static void reject(Check check) throws Exception { try { check.run(); fail("Invalid identity accepted"); } catch (SecurityException expected) { } }
}
