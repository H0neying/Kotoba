package app.kotobapath.offline;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import androidx.core.content.FileProvider;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.HttpsURLConnection;

/** Foreground daily check, verified download, then Android's user-confirmed update installer. */
final class AppUpdater {
    private final Activity activity;
    private final ChatGptClient.Events events;
    private final SharedPreferences preferences;
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile boolean closed;
    private boolean awaitingPermission;
    private File pendingFile;
    private JSONObject pendingInfo;
    AppUpdater(Activity activity, ChatGptClient.Events events) {
        this.activity = activity; this.events = events;
        preferences = activity.getSharedPreferences("app-updates", 0);
    }
    private String repository() {
        String selected = preferences.getString("repository", BuildConfig.UPDATE_REPOSITORY);
        String migrated = UpdatePolicy.migratedRepository(selected, BuildConfig.UPDATE_REPOSITORY);
        if (!selected.equals(migrated)) preferences.edit().putString("repository", migrated).apply();
        return migrated;
    }
    private void message(String text) { events.send("kotoba-message", text); }
    private void ui(Runnable action) {
        activity.runOnUiThread(() -> { if (!closed && !activity.isFinishing() && !activity.isDestroyed()) action.run(); });
    }
    void settings() {
        ui(() -> {
            LinearLayout layout = new LinearLayout(activity); layout.setOrientation(LinearLayout.VERTICAL);
            int pad = (int) (20 * activity.getResources().getDisplayMetrics().density);
            layout.setPadding(pad, pad, pad, 0);
            EditText field = new EditText(activity); field.setSingleLine(true);
            field.setHint("GitHub 계정명/저장소명"); field.setText(repository()); layout.addView(field);
            Switch auto = new Switch(activity); auto.setText("앱 실행 시 하루 한 번 자동 확인");
            auto.setChecked(preferences.getBoolean("auto", true)); layout.addView(auto);
            new AlertDialog.Builder(activity).setTitle("앱 업데이트 · " + BuildConfig.VERSION_NAME)
                .setMessage("새 버전을 확인하고 APK를 다운로드합니다. 마지막 설치는 Android에서 확인하며 기존 학습 기록을 유지합니다.")
                .setView(layout).setPositiveButton("저장하고 확인", (d, w) -> {
                    try {
                        String repo = UpdatePolicy.repository(field.getText().toString());
                        preferences.edit().putString("repository", repo).putBoolean("auto", auto.isChecked()).apply(); check(true);
                    } catch (Exception error) { message(error.getMessage()); }
                }).setNeutralButton("자동 확인 설정 저장", (d, w) -> {
                    try {
                        String text = field.getText().toString().trim();
                        String repo = text.isEmpty() ? "" : UpdatePolicy.repository(text);
                        preferences.edit().putString("repository", repo).putBoolean("auto", auto.isChecked()).apply();
                        message("업데이트 설정을 저장했습니다.");
                    } catch (Exception error) { message(error.getMessage()); }
                }).setNegativeButton("닫기", null).show();
        });
    }
    void check(boolean manual) {
        if (repository().isEmpty()) { if (manual) settings(); return; }
        if (!manual && (!preferences.getBoolean("auto", true)
                || System.currentTimeMillis() - preferences.getLong("lastAttempt", 0) < 24 * 60 * 60 * 1000L)) return;
        if (!busy.compareAndSet(false, true)) { if (manual) message("업데이트를 확인하거나 다운로드 중입니다."); return; }
        preferences.edit().putLong("lastAttempt", System.currentTimeMillis()).apply();
        work.execute(() -> {
            try {
                String repo = UpdatePolicy.repository(repository());
                HttpsURLConnection connection = downloadConnection("https://github.com/" + repo + "/releases/latest/download/update.json");
                JSONObject info;
                try {
                    if (connection.getResponseCode() == 404) { if (manual) message("아직 배포된 업데이트가 없습니다."); return; }
                    if (connection.getResponseCode() != 200) throw new java.io.IOException("업데이트 서버에 연결하지 못했습니다.");
                    info = new JSONObject(Net.read(connection.getInputStream(), 65536));
                } finally { connection.disconnect(); }
                UpdatePolicy.validate(info, repo, activity.getPackageName());
                if (info.getLong("versionCode") <= BuildConfig.VERSION_CODE) {
                    if (manual) message("현재 최신 버전입니다."); return;
                }
                String notes = info.optString("notes", "새 버전이 준비됐습니다.");
                if (notes.length() > 2000) notes = notes.substring(0, 2000);
                String detail = "새 버전 " + info.getString("versionName") + "\n\n" + notes
                    + "\n\n학습 기록을 유지하며 업데이트합니다. 필요하면 설정에서 먼저 백업하세요.";
                ui(() -> new AlertDialog.Builder(activity).setTitle("업데이트가 있습니다")
                    .setMessage(detail).setPositiveButton("다운로드", (d, w) -> download(info, repo))
                    .setNegativeButton("나중에", null).show());
            } catch (Exception error) { if (manual) message("업데이트를 확인하지 못했습니다. 인터넷 연결과 배포 주소를 확인하세요."); }
            finally { busy.set(false); }
        });
    }
    static HttpsURLConnection downloadConnection(String start) throws Exception {
        String url = start;
        for (int redirects = 0; redirects < 6; redirects++) {
            URL address = new URL(url);
            if (!UpdatePolicy.downloadHost(address.getHost()) || address.getUserInfo() != null || address.getPort() != -1)
                throw new SecurityException("Unsupported download host");
            HttpsURLConnection connection = Net.connect(url, null);
            int status = connection.getResponseCode();
            if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                String location = connection.getHeaderField("Location"); connection.disconnect();
                if (location == null) throw new java.io.IOException("Invalid redirect");
                url = new URL(address, location).toString(); continue;
            }
            return connection;
        }
        throw new java.io.IOException("Too many redirects");
    }
    private void download(JSONObject info, String repo) {
        if (!busy.compareAndSet(false, true)) return;
        message("업데이트 APK를 다운로드하고 확인합니다. 잠시 기다려 주세요.");
        work.execute(() -> {
            File file = null;
            try {
                UpdatePolicy.validate(info, repo, activity.getPackageName());
                File directory = new File(activity.getCacheDir(), "updates");
                if (!directory.isDirectory() && !directory.mkdirs()) throw new java.io.IOException("No update cache");
                file = new File(directory, "update.apk");
                HttpsURLConnection connection = downloadConnection(info.getString("apkUrl"));
                try {
                    if (connection.getResponseCode() != 200) throw new java.io.IOException("Download failed");
                    try (InputStream in = connection.getInputStream(); FileOutputStream out = new FileOutputStream(file)) {
                        byte[] buffer = new byte[16384]; int n; long total = 0;
                        while ((n = in.read(buffer)) != -1) {
                            if (closed || (total += n) > info.getLong("size")) throw new java.io.IOException("Download interrupted");
                            out.write(buffer, 0, n);
                        }
                        out.getFD().sync();
                        if (total != info.getLong("size")) throw new java.io.IOException("Incomplete APK");
                    }
                } finally { connection.disconnect(); }
                verify(file, info); File ready = file;
                ui(() -> {
                    pendingFile = ready; pendingInfo = info;
                    new AlertDialog.Builder(activity).setTitle("업데이트 준비 완료")
                        .setMessage("APK의 무결성과 앱 서명을 확인했습니다. Android 설치 화면에서 업데이트를 확인하세요.")
                        .setPositiveButton("설치 계속", (d, w) -> requestInstall()).setNegativeButton("나중에", null).show();
                });
            } catch (Exception error) {
                if (file != null && file.exists()) file.delete();
                message("업데이트 파일을 검증하지 못했습니다. 기존 앱과 학습 기록을 유지했습니다.");
            } finally { busy.set(false); }
        });
    }
    private void verify(File file, JSONObject info) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) { byte[] bytes = new byte[16384]; int n; while ((n = in.read(bytes)) != -1) digest.update(bytes, 0, n); }
        StringBuilder hash = new StringBuilder(); for (byte b : digest.digest()) hash.append(String.format(java.util.Locale.US, "%02x", b & 255));
        if (!hash.toString().equalsIgnoreCase(info.getString("sha256"))) throw new SecurityException("APK checksum mismatch");
        PackageManager pm = activity.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo candidate = pm.getPackageArchiveInfo(file.getAbsolutePath(), flags);
        PackageInfo current = pm.getPackageInfo(activity.getPackageName(), flags);
        long version = candidate == null ? -1 : Build.VERSION.SDK_INT >= 28 ? candidate.getLongVersionCode() : candidate.versionCode;
        if (candidate == null || !activity.getPackageName().equals(candidate.packageName)
                || version != info.getLong("versionCode") || version <= BuildConfig.VERSION_CODE
                || !signatures(candidate).equals(signatures(current)) || signatures(candidate).isEmpty())
            throw new SecurityException("APK package or signer mismatch");
    }
    private static Set<String> signatures(PackageInfo info) throws Exception {
        Signature[] signatures = Build.VERSION.SDK_INT >= 28
            ? info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners() : info.signatures;
        Set<String> values = new HashSet<>();
        if (signatures != null) for (Signature signature : signatures)
            values.add(java.util.Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())));
        return values;
    }
    private void requestInstall() {
        if (pendingFile == null || pendingInfo == null) return;
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            awaitingPermission = true;
            try { activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + activity.getPackageName()))); }
            catch (Exception error) { awaitingPermission = false; message("Android 설정에서 Kotoba의 앱 설치를 허용해 주세요."); }
            return;
        }
        work.execute(() -> {
            try {
                verify(pendingFile, pendingInfo);
                Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".updates", pendingFile);
                ui(() -> {
                    try { activity.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,
                        "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
                    catch (Exception error) { message("Android 설치 화면을 열지 못했습니다."); }
                });
            } catch (Exception error) { message("설치할 APK를 다시 검증하지 못했습니다."); }
        });
    }
    void resume() {
        if (awaitingPermission) {
            awaitingPermission = false;
            if (activity.getPackageManager().canRequestPackageInstalls()) requestInstall();
            else message("설치 권한을 허용하지 않아 업데이트하지 않았습니다.");
        }
    }
    void close() { closed = true; work.shutdown(); }
}
