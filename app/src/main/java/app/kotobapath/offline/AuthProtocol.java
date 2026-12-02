package app.kotobapath.offline;

import org.json.JSONArray;
import org.json.JSONObject;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

/** Pure protocol logic, also exercised by JVM tests. */
final class AuthProtocol {
    static final String ISSUER = "https://auth.openai.com";
    static final String RESOURCE = "https://api.openai.com/v1";
    static String random() {
        byte[] bytes = new byte[32]; new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    static String challenge(String verifier) throws Exception {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
    }
    static boolean equal(String expected, String actual) {
        return expected != null && actual != null && MessageDigest.isEqual(
            expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }
    static boolean sharing(JSONObject tokens) {
        Set<String> scopes = new HashSet<>(java.util.Arrays.asList(tokens.optString("scope").split("\\s+")));
        return scopes.contains("resource.invoke") && scopes.contains("chatgpt.tokens.use.direct")
            && !tokens.optString("access_token").isEmpty();
    }
    static JSONObject verify(String token, JSONObject jwks, String clientId, String nonce, long now) throws Exception {
        String[] parts = token.split("\\.");
        if (parts.length != 3) throw new SecurityException("Invalid identity token");
        Base64.Decoder decoder = Base64.getUrlDecoder();
        JSONObject header = new JSONObject(new String(decoder.decode(parts[0]), StandardCharsets.UTF_8));
        if (!"RS256".equals(header.optString("alg"))) throw new SecurityException("Unsupported identity signature");
        JSONObject key = null; JSONArray keys = jwks.getJSONArray("keys");
        for (int i = 0; i < keys.length(); i++) {
            JSONObject candidate = keys.getJSONObject(i);
            if (header.getString("kid").equals(candidate.optString("kid"))
                    && "RSA".equals(candidate.optString("kty"))
                    && (!candidate.has("use") || "sig".equals(candidate.optString("use")))
                    && (!candidate.has("alg") || "RS256".equals(candidate.optString("alg")))) key = candidate;
        }
        if (key == null) throw new SecurityException("Unknown identity key");
        RSAPublicKeySpec spec = new RSAPublicKeySpec(new BigInteger(1, decoder.decode(key.getString("n"))),
            new BigInteger(1, decoder.decode(key.getString("e"))));
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initVerify(KeyFactory.getInstance("RSA").generatePublic(spec));
        signature.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        if (!signature.verify(decoder.decode(parts[2]))) throw new SecurityException("Invalid identity signature");
        JSONObject claims = new JSONObject(new String(decoder.decode(parts[1]), StandardCharsets.UTF_8));
        boolean audience = clientId.equals(claims.optString("aud"));
        JSONArray audiences = claims.optJSONArray("aud");
        if (audiences != null) {
            for (int i = 0; i < audiences.length(); i++) audience |= clientId.equals(audiences.optString(i));
            if (audiences.length() > 1 && !clientId.equals(claims.optString("azp"))) audience = false;
        }
        if (!ISSUER.equals(claims.optString("iss")) || !audience
                || !equal(nonce, claims.optString("nonce")) || claims.optString("sub").isEmpty()
                || claims.optLong("exp", 0) <= now || claims.optLong("iat", now + 1) > now + 60
                || claims.optLong("nbf", 0) > now + 60)
            throw new SecurityException("Invalid identity claims");
        return claims;
    }
}
