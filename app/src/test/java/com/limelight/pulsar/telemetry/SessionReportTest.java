package com.limelight.pulsar.telemetry;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.List;

/** PULSAR Fase 7: informe de fin de sesión (agregación, anomalías, pausas de vídeo y almacén local). */
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
@RunWith(RobolectricTestRunner.class)
public class SessionReportTest {

    private static final long MS = 1_000_000L;

    private static StreamTelemetry.Snapshot second(double rxFps, long lost) {
        StreamTelemetry.Snapshot s = new StreamTelemetry.Snapshot();
        s.streamFps = 60;
        s.received = Math.round(rxFps);
        s.receivedFps = rxFps;
        s.lost = lost;
        s.bitrateMbps = 10;
        return s;
    }

    private static long rtt(long ms, long varMs) {
        return (ms << 32) | varMs;
    }

    @Test
    public void agregaSegundosYDetectaAnomalias() {
        Context c = ApplicationProvider.getApplicationContext();
        SessionReport r = new SessionReport();
        r.onSecond(second(0, 0), 5, 0, 120, -1);        // arranque sin vídeo: no cuenta
        r.onSecond(second(60, 0), 5, 0, 120, rtt(4, 1));
        r.onSecond(second(60, 3), 7, 1, 120, rtt(6, 2)); // pérdidas
        r.onSecond(second(30, 0), 9, 3, 60, rtt(20, 8)); // FPS bajos, térmico severo, cambio de Hz
        r.onPoorConnection();
        assertEquals(3, r.seconds);
        assertEquals(1, r.lossSeconds);
        assertEquals(1, r.lowFpsSeconds);
        assertEquals(1, r.hzChanges);
        assertEquals(1, r.severeSeconds);
        assertEquals(3, r.maxThermal);
        assertEquals(30, r.rxFps.min, 1e-9);
        assertEquals(50, r.rxFps.mean(), 1e-9);

        StreamTelemetry.Snapshot session = second(50, 3);
        session.received = 150;
        session.lossEvents = 1;
        session.decoded = 150;
        session.dropped = 5; // > 1 %
        session.codec = "HEVC";
        session.decoderName = "c2.test.hevc";
        session.width = 1920;
        session.height = 1080;
        session.seconds = 3;
        session.maxGapMs = Double.NaN;
        session.decodeMean = session.decodeP50 = session.decodeP95 = session.decodeP99 = session.decodeMax = Double.NaN;
        session.hostMean = session.hostMax = session.reassemblyMean = session.arrivalJitterMs = Double.NaN;
        SessionReport.Info info = new SessionReport.Info();
        info.chosenHz = 60;
        info.supportedHz = new float[]{60, 120};

        List<String> anomalies = r.anomalies(c, session, info);
        // pérdidas, aviso de conexión, FPS bajos, descartes, cambio de Hz, térmico (60 Hz sí es múltiplo de 60)
        assertEquals(anomalies.toString(), 6, anomalies.size());

        String text = r.format(c, session, info);
        assertTrue(text, text.startsWith(c.getString(com.limelight.R.string.rep_title)));
        assertTrue(text, text.contains("60, 120 Hz"));
        assertTrue(text, text.contains("c2.test.hevc"));
        assertTrue(text, text.contains("no medida")); // sin avisos de MediaCodec no se inventa la presentación
    }

    @Test
    public void detectaFrecuenciaIncompatible() {
        Context c = ApplicationProvider.getApplicationContext();
        SessionReport r = new SessionReport();
        StreamTelemetry.Snapshot s = second(60, 0);
        r.onSecond(s, 5, 0, 90, -1);
        SessionReport.Info info = new SessionReport.Info();
        List<String> anomalies = r.anomalies(c, s, info);
        assertEquals(anomalies.toString(), 1, anomalies.size()); // 90 Hz con 60 FPS: judder

        SessionReport r2 = new SessionReport();
        r2.onSecond(s, 5, 0, 119.88, -1);
        assertTrue(r2.anomalies(c, s, info).isEmpty()); // 119,88 Hz con 60 FPS es múltiplo
    }

    @Test
    public void sinVideoNoHayInforme() {
        Context c = ApplicationProvider.getApplicationContext();
        assertNull(new SessionReport().format(c, new StreamTelemetry.Snapshot(), new SessionReport.Info()));
    }

    @Test
    public void colectorCuentaPausasDeVideo() {
        StreamTelemetry t = new StreamTelemetry();
        t.setStreamInfo("HEVC", 1920, 1080, 60);
        long now = 0;
        t.onFrameReceived(1000, 0, 1, now);
        t.onFrameReceived(1000, 0, 1, now += 16 * MS);
        t.onFrameReceived(1000, 0, 1, now += 700 * MS); // pausa
        t.onFrameReceived(1000, 0, 1, now += 16 * MS);
        StreamTelemetry.Snapshot s = t.sessionSnapshot();
        assertEquals(1, s.pauses);
        assertEquals(700.0, s.maxGapMs, 1e-9);
    }

    @Test
    public void almacenGuardaLosUltimos() throws Exception {
        Context c = ApplicationProvider.getApplicationContext();
        for (int i = 0; i < SessionReport.KEEP + 5; i++) {
            SessionReport.save(c, 1_700_000_000_000L + i, "informe " + i);
        }
        File[] files = SessionReport.list(c);
        assertEquals(SessionReport.KEEP, files.length);
        assertEquals("informe " + (SessionReport.KEEP + 4), SessionReport.read(files[0])); // el más reciente primero
        SessionReport.deleteAll(c);
        assertEquals(0, SessionReport.list(c).length);
    }
}
