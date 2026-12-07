package app.kotobapath.offline;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import java.util.List;
import java.util.function.Consumer;

/** A single press-to-talk session using the phone's configured speech recognition service. */
final class JapaneseDictation {
    static final int PERMISSION_REQUEST = 305;
    private final Activity activity;
    private final Runnable systemInput;
    private final Consumer<String> result;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Session active;
    private boolean requestingPermission;
    private boolean closed;

    JapaneseDictation(Activity activity, Runnable systemInput, Consumer<String> result) {
        this.activity = activity;
        this.systemInput = systemInput;
        this.result = result;
    }

    static Intent intent() {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ja-JP")
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
    }

    void start() {
        if (!canShow() || requestingPermission || active != null) return;
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestingPermission = true;
            activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, PERMISSION_REQUEST);
            return;
        }
        listen();
    }

    void onPermissionResult() {
        if (!requestingPermission) return;
        requestingPermission = false;
        handler.post(() -> {
            if (!canShow()) return;
            if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) listen();
            else showPermissionHelp();
        });
    }

    private void showPermissionHelp() {
        new AlertDialog.Builder(activity).setTitle("마이크 권한이 필요해요")
            .setMessage("일본어로 말하려면 앱 권한에서 Kotoba의 마이크를 ‘앱 사용 중에만 허용’으로 설정해 주세요. 답변 칸에 직접 입력할 수도 있어요.")
            .setPositiveButton("앱 권한 설정", (dialog, which) -> {
                Intent settings = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", activity.getPackageName(), null));
                try { activity.startActivity(settings); }
                catch (ActivityNotFoundException ignored) { }
            })
            .setNegativeButton("닫기", null).show();
    }

    private void listen() {
        if (!canShow() || active != null) return;
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
            systemInput.run();
            return;
        }
        try {
            active = new Session(SpeechRecognizer.createSpeechRecognizer(activity));
            active.start();
        } catch (SecurityException error) {
            cancel();
            showPermissionHelp();
        } catch (RuntimeException error) {
            cancel();
            showError(SpeechRecognizer.ERROR_CLIENT);
        }
    }

    private boolean canShow() {
        return !closed && !activity.isFinishing() && !activity.isDestroyed();
    }

    private void showError(int error) {
        if (!canShow()) return;
        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                && activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            showPermissionHelp();
            return;
        }
        new AlertDialog.Builder(activity).setTitle("일본어 음성을 받아쓰지 못했어요")
            .setMessage(errorMessage(error))
            .setPositiveButton("다시 시도", (dialog, which) -> start())
            .setNeutralButton("시스템 음성 입력", (dialog, which) -> systemInput.run())
            .setNegativeButton("직접 입력", null).show();
    }

    static String errorMessage(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_AUDIO:
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "빠른 설정의 ‘마이크 액세스’와 Kotoba의 마이크 권한을 확인해 주세요. 음성 입력 앱이 Google이라면 Google 앱의 마이크 권한도 확인해 보세요.";
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "음성 입력 서비스에 연결하지 못했어요. 인터넷 연결을 확인한 뒤 다시 말해 주세요.";
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
            case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                return "현재 음성 입력 서비스에서 일본어를 사용할 수 없어요. 기기의 음성 입력 앱에서 일본어를 추가하거나 시스템 음성 입력으로 시도해 보세요.";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
            case SpeechRecognizer.ERROR_NO_MATCH:
                return "일본어 문장을 듣지 못했어요. 주변 소음을 줄이고 ‘듣고 있어요’가 표시되면 말해 주세요.";
            default:
                return "휴대폰의 음성 입력 서비스가 응답하지 않았어요. 잠시 뒤 다시 시도하거나 시스템 음성 입력을 열어 보세요.";
        }
    }

    void cancel() {
        if (active != null) active.release();
    }

    void close() {
        closed = true;
        requestingPermission = false;
        handler.removeCallbacksAndMessages(null);
        cancel();
    }

    private final class Session implements RecognitionListener {
        private final SpeechRecognizer recognizer;
        private final Runnable timeout = () -> onError(SpeechRecognizer.ERROR_CLIENT);
        private AlertDialog dialog;

        Session(SpeechRecognizer recognizer) {
            this.recognizer = recognizer;
        }

        void start() {
            dialog = new AlertDialog.Builder(activity).setTitle("일본어 말하기")
                .setMessage("마이크를 준비하고 있어요. 휴대폰의 음성 입력 서비스는 인터넷을 사용할 수 있어요.")
                .setNegativeButton("취소", null)
                .setPositiveButton("완료", null).create();
            dialog.setOnDismissListener(ignored -> { if (active == this) release(); });
            dialog.show();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                waitingForText();
                recognizer.stopListening();
            });
            recognizer.setRecognitionListener(this);
            handler.postDelayed(timeout, 25000);
            recognizer.startListening(intent());
        }

        void release() {
            active = null;
            handler.removeCallbacks(timeout);
            recognizer.destroy();
            if (dialog != null) dialog.dismiss();
        }

        private void waitingForText() {
            if (active != this) return;
            dialog.setMessage("말한 내용을 글자로 바꾸고 있어요…");
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        }

        @Override public void onReadyForSpeech(Bundle params) {
            if (active != this) return;
            dialog.setMessage("듣고 있어요. 일본어로 말해 주세요.");
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
        }
        @Override public void onEndOfSpeech() { waitingForText(); }
        @Override public void onError(int error) {
            if (active != this) return;
            release();
            showError(error);
        }
        @Override public void onResults(Bundle bundle) {
            if (active != this) return;
            List<String> words = bundle.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String text = words == null || words.isEmpty() ? null : words.get(0);
            if (text == null || text.trim().isEmpty()) {
                onError(SpeechRecognizer.ERROR_NO_MATCH);
                return;
            }
            release();
            result.accept(text);
        }
        @Override public void onBeginningOfSpeech() { }
        @Override public void onRmsChanged(float rmsdB) { }
        @Override public void onBufferReceived(byte[] buffer) { }
        @Override public void onPartialResults(Bundle results) { }
        @Override public void onEvent(int eventType, Bundle params) { }
    }
}
