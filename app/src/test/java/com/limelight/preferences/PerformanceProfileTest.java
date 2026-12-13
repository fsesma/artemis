package com.limelight.preferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** PULSAR Fase 7: los perfiles fijan el ritmo de fotogramas y la baja latencia; "Personalizado" no toca nada. */
public class PerformanceProfileTest {

    private static PreferenceConfiguration custom() {
        PreferenceConfiguration c = new PreferenceConfiguration();
        c.framePacingValue = "warp";
        c.framePacing = PreferenceConfiguration.FRAME_PACING_MIN_LATENCY;
        c.framePacingWarpFactor = 2;
        c.enableUltraLowLatency = true;
        c.preferLowerDelays = true;
        return c;
    }

    private static PreferenceConfiguration with(String profile) {
        PreferenceConfiguration c = custom();
        c.performanceProfile = profile;
        PreferenceConfiguration.applyPerformanceProfile(c);
        return c;
    }

    @Test
    public void perfiles() {
        PreferenceConfiguration stable = with(PreferenceConfiguration.PROFILE_STABLE);
        assertEquals(PreferenceConfiguration.FRAME_PACING_MAX_SMOOTHNESS, stable.framePacing);
        assertEquals("smoothness", stable.framePacingValue);
        assertFalse(stable.enableUltraLowLatency);

        PreferenceConfiguration balanced = with(PreferenceConfiguration.PROFILE_BALANCED);
        assertEquals(PreferenceConfiguration.FRAME_PACING_BALANCED, balanced.framePacing);
        assertFalse(balanced.enableUltraLowLatency);
        assertFalse(balanced.preferLowerDelays);

        PreferenceConfiguration low = with(PreferenceConfiguration.PROFILE_LOW_LATENCY);
        assertEquals(PreferenceConfiguration.FRAME_PACING_MIN_LATENCY, low.framePacing);
        assertEquals(0, low.framePacingWarpFactor);
        assertTrue(low.enableUltraLowLatency);
        assertFalse(low.preferLowerDelays);
    }

    @Test
    public void personalizadoNoCambiaNada() {
        PreferenceConfiguration c = with(PreferenceConfiguration.PROFILE_CUSTOM);
        assertEquals("warp", c.framePacingValue);
        assertEquals(2, c.framePacingWarpFactor);
        assertTrue(c.enableUltraLowLatency);
        assertTrue(c.preferLowerDelays);
    }
}
