package app.kotobapath.offline;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/** Prevent the local OAuth listener from freezing while the browser is foreground. */
public final class AuthKeepAliveService extends Service {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timeout = this::stopSelf;
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String channel = "chatgpt-sign-in";
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
            channel, "ChatGPT 로그인", NotificationManager.IMPORTANCE_LOW));
        PendingIntent back = PendingIntent.getActivity(this, 410,
            new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, channel).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("ChatGPT 로그인 진행 중").setContentText("브라우저에서 로그인한 뒤 Kotoba로 돌아오세요.")
            .setContentIntent(back).setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(410, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(410, notification);
        handler.removeCallbacks(timeout); handler.postDelayed(timeout, 11 * 60 * 1000L);
        return START_NOT_STICKY;
    }
    @Override public void onDestroy() { handler.removeCallbacks(timeout); stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
