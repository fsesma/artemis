package com.limelight.preferences;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.os.Looper;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import com.limelight.R;
import com.limelight.TestLogSuppressor;
import com.limelight.pulsar.telemetry.SessionReport;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

/** PULSAR Fase 7: Ajustes reales — el perfil bloquea sus ajustes y el visor de informes abre sin fallar. */
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
@RunWith(RobolectricTestRunner.class)
public class StreamSettingsPhase7Test {

    @BeforeClass
    public static void suppressLogs() {
        TestLogSuppressor.install();
    }

    @Test
    public void perfilYVisorDeInformes() throws Exception {
        StreamSettings activity = Robolectric.buildActivity(StreamSettings.class).setup().get();
        shadowOf(Looper.getMainLooper()).idle();
        PreferenceFragmentCompat f = (PreferenceFragmentCompat) activity.getSupportFragmentManager().findFragmentById(R.id.stream_settings);
        assertNotNull(f);

        Preference pacing = f.findPreference("frame_pacing");
        ListPreference profile = f.findPreference("list_performance_profile");
        assertFalse(pacing.isEnabled()); // perfil por defecto: Equilibrado
        assertTrue(profile.callChangeListener(PreferenceConfiguration.PROFILE_CUSTOM));
        assertTrue(pacing.isEnabled());

        SessionReport.save(activity, 1_700_000_000_000L, "PULSAR · Informe de sesión\nFecha: x\nServidor: y\n");
        f.findPreference("session_reports").performClick();
        shadowOf(Looper.getMainLooper()).idle();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
    }
}
