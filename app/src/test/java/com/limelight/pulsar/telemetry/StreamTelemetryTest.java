package com.limelight.pulsar.telemetry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
@RunWith(RobolectricTestRunner.class)
public class StreamTelemetryTest {

    private static final long MS = 1_000_000L;

    @Test
    public void histogramaPercentilesYMedia() {
        Histogram h = new Histogram();
        for (int i = 1; i <= 100; i++) h.addUs(i * 100L); // 0,1 … 10,0 ms
        assertEquals(5.05, h.meanMs(), 1e-9);
        assertEquals(5.0, h.percentileMs(50), 0.1);
        assertEquals(9.9, h.percentileMs(99), 0.1);
        assertEquals(10.0, h.maxMs(), 1e-9);
        h.addUs(500_000); // desbordamiento (500 ms)
        assertEquals(500.0, h.percentileMs(100), 1e-9);
        h.clear();
        assertTrue(Double.isNaN(h.percentileMs(50)));
    }

    @Test
    public void colectorMideDecodificacionPresentacionYPerdidas() {
        StreamTelemetry t = new StreamTelemetry();
        t.setStreamInfo("HEVC", 2560, 1440, 120);
        t.setExpectedFrameIntervalNs(8 * MS);
        long base = 1_000 * MS;

        for (int f = 0; f < 10; f++) {
            long now = base + f * 8 * MS;
            long pts = 1_000_000L + f * 8_000L;
            t.onFrameReceived(50_000, 40 /* 4,0 ms en el host */, 1, now);
            t.onEnqueue(pts, now);
            t.onDecoded(pts, now + 2 * MS);           // 2 ms de decodificación
            t.onRendered();
            // fotograma 5 se muestra 3 periodos después del 4: dos repeticiones estimadas
            long shown = now + 10 * MS + (f >= 5 ? 16 * MS : 0);
            t.onDisplayed(pts, shown);                // 8 ms de presentación (salvo el salto)
        }
        t.onDropped();
        t.onFramesLost(3);
        t.onFramesLost(0); // sin efecto

        StreamTelemetry.Snapshot w = t.takeWindow();
        assertEquals(10, w.received);
        assertEquals(10, w.decoded);
        assertEquals(10, w.rendered);
        assertEquals(10, w.displayed);
        assertEquals(1, w.dropped);
        assertEquals(3, w.lost);
        assertEquals(1, w.lossEvents);
        assertEquals(2, w.repeated);
        assertEquals(2.0, w.decodeP50, 0.1);
        assertEquals(8.0, w.presentP50, 0.1);
        assertEquals(4.0, w.hostMean, 1e-9);
        assertEquals(0.0, w.arrivalJitterMs, 1e-6);   // llegadas cada 8 ms exactos
        assertEquals("HEVC", w.codec);

        // La ventana se reinicia; la sesión conserva todo
        StreamTelemetry.Snapshot empty = t.takeWindow();
        assertEquals(0, empty.received);
        assertTrue(Double.isNaN(empty.decodeP50));
        assertEquals(10, t.sessionSnapshot().received);
        assertEquals(3, t.sessionSnapshot().lost);
    }

    @Test
    public void panelDistingueMedidoEstimadoYNoDisponible() {
        Context c = ApplicationProvider.getApplicationContext();
        StreamTelemetry t = new StreamTelemetry();
        t.setStreamInfo("HEVC", 2560, 1440, 120);
        t.setDecoderName("c2.qti.hevc.decoder");
        t.onFrameReceived(1000, 0, 1, 1_000 * MS);
        t.onEnqueue(5, 1_000 * MS);
        t.onDecoded(5, 1_002 * MS);
        t.onRendered(); // sin avisos de presentación: "presentados" pasa a estimado
        StreamTelemetry.Snapshot s = t.takeWindow();

        TelemetryMonitor.SystemSample sys = new TelemetryMonitor.SystemSample();
        String full = TelemetryMonitor.formatFull(c, s, sys, -1, 0);
        assertTrue(full, full.startsWith("HEVC · 2560×1440 · 120 FPS · pantalla —"));
        assertTrue(full, full.contains("presentados ≈"));
        assertTrue(full, full.contains("repetidos —"));
        assertTrue(full, full.contains("Red: RTT —"));
        assertTrue(full, full.contains("pérdida de paquetes —"));
        assertTrue(full, full.contains("Decodificador: c2.qti.hevc.decoder · OK"));
        assertTrue(full, full.contains("el RTT no es la latencia total"));
        assertFalse(full, full.contains("NaN"));

        long rtt = (3L << 32) | 1L;
        String compact = TelemetryMonitor.formatCompact(c, s, rtt);
        assertTrue(compact, compact.startsWith("RTT 3 ms · dec. 2"));
        assertFalse(compact, compact.contains("NaN"));
    }
}
