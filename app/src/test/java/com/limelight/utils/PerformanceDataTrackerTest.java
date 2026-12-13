package com.limelight.utils;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.preference.PreferenceManager;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
@RunWith(RobolectricTestRunner.class)
public class PerformanceDataTrackerTest {

    @Test
    public void exportaTextoLegibleYNullSinRegistros() {
        Context ctx = ApplicationProvider.getApplicationContext();
        PerformanceDataTracker tracker = new PerformanceDataTracker();
        assertNull(tracker.toText(ctx));

        PreferenceManager.getDefaultSharedPreferences(ctx).edit().putString("performance_log",
                "[{\"Device\":\"SM-S928B\",\"OS Version\":\"35\",\"App Version\":\"1.0\",\"Codec\":\"HEVC\","
                        + "\"Decoding Time (ms)\":\"2.10\",\"Performance Stats Log\":\"Vídeo: 2560x1440\","
                        + "\"Bitrate (Mbps)\":\"50\",\"Resolution\":\"2560x1440\",\"Frame Rate (FPS)\":\"120 FPS\","
                        + "\"Average Latency\":\"3 ms\",\"Frame Pacing\":\"Equilibrado\",\"Date/Time\":\"2026-12-13 10:00\"}]")
                .commit();

        String text = tracker.toText(ctx);
        assertTrue(text, text.startsWith("PULSAR: registros de rendimiento"));
        assertTrue(text, text.contains("Dispositivo: SM-S928B (API 35) · PULSAR 1.0"));
        assertTrue(text, text.contains("Códec: HEVC · 2560x1440 · 120 FPS · 50 Mbps"));
        assertTrue(text, text.contains("Decodificación: mínima 2.10 ms · media 3 ms"));
    }
}
