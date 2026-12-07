package app.kotobapath.offline;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.speech.RecognizerIntent;
import android.test.AndroidTestCase;
import java.util.Arrays;

@SuppressWarnings("deprecation")
public final class JapaneseDictationDeviceTest extends AndroidTestCase {
    public void testPackagedMicrophonePermissionAndJapaneseRecognitionRequest() throws Exception {
        PackageManager packages = getContext().getPackageManager();
        PackageInfo app = packages.getPackageInfo(getContext().getPackageName(), PackageManager.GET_PERMISSIONS);
        assertTrue(Arrays.asList(app.requestedPermissions).contains(Manifest.permission.RECORD_AUDIO));

        Intent recognition = JapaneseDictation.intent();
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, recognition.getAction());
        assertEquals("ja-JP", recognition.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE));
        assertEquals(RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            recognition.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL));
        assertFalse(recognition.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false));
    }
}
