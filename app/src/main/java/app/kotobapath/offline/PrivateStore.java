package app.kotobapath.offline;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Account tokens stay in Android Keystore-encrypted, non-backup native storage. */
final class PrivateStore {
    private final AtomicFile file;
    private final String alias;
    PrivateStore(Context context) {
        this(context, "chatgpt-accounts", ".chatgpt.accounts");
    }
    PrivateStore(Context context, String name, String keySuffix) {
        if (!name.matches("[a-z-]+") || !keySuffix.matches("[a-z.]+")) throw new IllegalArgumentException("Invalid private store");
        file = new AtomicFile(new File(context.getNoBackupFilesDir(), name + ".bin"));
        alias = context.getPackageName() + keySuffix;
    }
    private SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore"); store.load(null);
        if (store.containsAlias(alias)) return (SecretKey) store.getKey(alias, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }
    synchronized JSONObject load() throws Exception {
        if (!file.getBaseFile().exists()) return new JSONObject().put("profiles", new org.json.JSONArray());
        byte[] bytes = file.readFully();
        if (bytes.length < 29 || bytes.length > 2 * 1024 * 1024) throw new SecurityException("Invalid account store");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Arrays.copyOf(bytes, 12)));
        return new JSONObject(new String(cipher.doFinal(Arrays.copyOfRange(bytes, 12, bytes.length)), StandardCharsets.UTF_8));
    }
    synchronized void save(JSONObject value) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] encrypted = cipher.doFinal(value.toString().getBytes(StandardCharsets.UTF_8));
        FileOutputStream out = file.startWrite();
        try {
            out.write(cipher.getIV()); out.write(encrypted); file.finishWrite(out);
        } catch (Exception error) { file.failWrite(out); throw error; }
    }
}
