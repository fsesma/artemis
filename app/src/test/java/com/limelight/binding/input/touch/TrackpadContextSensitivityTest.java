package com.limelight.binding.input.touch;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.limelight.nvstream.NvConnection;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** PULSAR: el slider de sensibilidad cambia el cursor del panel táctil al momento, sin recrear el contexto. */
@Config(sdk = {33})
@RunWith(RobolectricTestRunner.class)
public class TrackpadContextSensitivityTest {
    // Un paso de 8 px tiene multiplicador de precisión cbrt(8/8) = 1: el delta enviado es 8 × sensibilidad.
    private static void drag(TrackpadContext ctx, int fromX, long t) {
        ctx.setPointerCount(1);
        ctx.touchDownEvent(fromX, 100, t, true);
        ctx.touchMoveEvent(fromX + 8, 100, t + 16);
        ctx.touchUpEvent(fromX + 8, 100, t + 2000);
    }

    @Test
    public void sensitivityChangeAppliesToNextMove() {
        NvConnection conn = mock(NvConnection.class);
        TrackpadContext ctx = new TrackpadContext(conn, 0, false, 100, 100);

        drag(ctx, 100, 1000);
        verify(conn).sendMouseMove((short) 8, (short) 0);

        ctx.setSensitivity(250, 250);
        drag(ctx, 300, 10000);
        verify(conn).sendMouseMove((short) 20, (short) 0);
    }

    @Test
    public void negativeSensitivityStillInvertsAxis() {
        NvConnection conn = mock(NvConnection.class);
        TrackpadContext ctx = new TrackpadContext(conn, 0, false, 100, 100);

        ctx.setSensitivity(-50, 100);
        drag(ctx, 100, 1000);
        verify(conn).sendMouseMove((short) -4, (short) 0);
    }
}
