package com.limelight.pulsar.telemetry;

import android.content.Context;

import com.limelight.R;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Informe de fin de sesión: agrega cada segundo de telemetría ({@link TelemetryMonitor}) y, al terminar, lo
 * resume en texto con promedios, percentiles, máximos y anomalías. Solo usa valores medidos; lo que no se midió
 * sale como "—" o "no medido".
 *
 * <p>Los informes se guardan solo en el dispositivo ({@code filesDir/informes_sesion}, los {@link #KEEP} últimos).
 */
public final class SessionReport {

    static final int KEEP = 20;
    /** Segundos con FPS recibidos por debajo de esta fracción del objetivo cuentan como "FPS bajos". */
    static final double LOW_FPS_RATIO = 0.9;
    /** PowerManager.THERMAL_STATUS_SEVERE. */
    static final int THERMAL_SEVERE = 3;
    /** Descartes o repeticiones por encima de esta fracción de los fotogramas se marcan como anomalía. */
    static final double FRAME_ANOMALY_RATIO = 0.01;
    private static final String DIR = "informes_sesion";

    /** Datos de la sesión que no vienen de la telemetría. */
    public static final class Info {
        public long startMs;
        public String host, app, profile, framePacing;
        public boolean ultraLowLatency;
        public int requestedKbps;
        /** Frecuencia elegida al preparar la pantalla y frecuencias disponibles a la resolución actual. */
        public float chosenHz;
        public float[] supportedHz = new float[0];
    }

    /** Mínimo, máximo y media de una serie por segundo. */
    static final class Stats {
        double min = Double.NaN, max = Double.NaN, sum;
        int n;

        void add(double v) {
            if (Double.isNaN(v)) return;
            min = n == 0 ? v : Math.min(min, v);
            max = n == 0 ? v : Math.max(max, v);
            sum += v;
            n++;
        }

        double mean() {
            return n == 0 ? Double.NaN : sum / n;
        }
    }

    private final Histogram rtt = new Histogram();
    private final Histogram rttVar = new Histogram();
    final Stats rxFps = new Stats(), mbps = new Stats(), cpu = new Stats(), hz = new Stats();
    int seconds, lossSeconds, lowFpsSeconds, hzChanges, severeSeconds, poorWarnings;
    int maxThermal = -1;
    private double lastHz = Double.NaN;
    private boolean started;

    /** Un segundo de telemetría. {@code rttInfo} como {@code MoonBridge.getEstimatedRttInfo()} (-1 = sin dato). */
    synchronized void onSecond(StreamTelemetry.Snapshot w, double cpuPercent, int thermalStatus, double displayHz, long rttInfo) {
        // Los segundos de arranque, antes del primer fotograma, no son de la sesión
        if (!started) {
            if (w.received == 0) return;
            started = true;
        }
        seconds++;
        if (w.lost > 0) lossSeconds++;
        if (w.streamFps > 0 && w.receivedFps < LOW_FPS_RATIO * w.streamFps) lowFpsSeconds++;
        rxFps.add(w.receivedFps);
        mbps.add(w.bitrateMbps);
        cpu.add(cpuPercent);
        if (thermalStatus > maxThermal) maxThermal = thermalStatus;
        if (thermalStatus >= THERMAL_SEVERE) severeSeconds++;
        if (!Double.isNaN(displayHz) && displayHz > 0) {
            if (!Double.isNaN(lastHz) && Math.round(displayHz) != Math.round(lastHz)) hzChanges++;
            lastHz = displayHz;
            hz.add(displayHz);
        }
        if (rttInfo >= 0) {
            rtt.addUs((rttInfo >>> 32) * 1000);
            rttVar.addUs((rttInfo & 0xFFFFFFFFL) * 1000);
        }
    }

    /** Aviso de moonlight-common-c (CONN_STATUS_POOR), se muestre o no en pantalla. */
    public synchronized void onPoorConnection() {
        poorWarnings++;
    }

    /** Texto del informe, o null si no llegó vídeo. */
    public synchronized String format(Context c, StreamTelemetry.Snapshot s, Info info) {
        if (s.received == 0) return null;
        String yes = c.getString(R.string.rep_yes), no = c.getString(R.string.rep_no);
        long secs = Math.round(s.seconds);

        StringBuilder sb = new StringBuilder(2048);
        line(sb, c.getString(R.string.rep_title));
        line(sb, c.getString(R.string.rep_line_when, date(info.startMs), c.getString(R.string.rep_duration, secs / 60, secs % 60)));
        line(sb, c.getString(R.string.rep_line_host, orNa(info.host), orNa(info.app)));
        line(sb, c.getString(R.string.rep_line_stream, s.codec, s.width + "×" + s.height, s.streamFps,
                info.requestedKbps > 0 ? fmt("%.1f Mbps", info.requestedKbps / 1000.0) : TelemetryMonitor.NA,
                s.decoderName.isEmpty() ? TelemetryMonitor.NA : s.decoderName));
        line(sb, c.getString(R.string.rep_line_profile, orNa(info.profile), orNa(info.framePacing), info.ultraLowLatency ? yes : no));

        sb.append('\n');
        line(sb, c.getString(R.string.rep_section_net));
        line(sb, c.getString(R.string.rep_line_rtt, ms(rtt.meanMs()), ms(rtt.percentileMs(50)), ms(rtt.percentileMs(95)), ms(rtt.maxMs())));
        line(sb, c.getString(R.string.rep_line_rtt_var, ms(rttVar.meanMs()), ms(rttVar.percentileMs(95)), ms(rttVar.maxMs())));
        line(sb, c.getString(R.string.rep_line_loss, s.lost, pct(s.lost, s.lost + s.received), s.lossEvents, lossSeconds, seconds));
        line(sb, c.getString(R.string.rep_line_pauses, s.pauses, ms(s.maxGapMs)));
        line(sb, c.getString(R.string.rep_line_poor, poorWarnings));
        line(sb, c.getString(R.string.rep_line_rx, num(rxFps.mean()), num(rxFps.min), num(rxFps.max)));
        line(sb, c.getString(R.string.rep_line_bitrate, TelemetryMonitor.mbps(mbps.mean()), TelemetryMonitor.mbps(mbps.min), TelemetryMonitor.mbps(mbps.max)));
        line(sb, c.getString(R.string.rep_line_arrival, ms(s.arrivalJitterMs), ms(s.reassemblyMean)));

        sb.append('\n');
        line(sb, c.getString(R.string.rep_section_display));
        line(sb, c.getString(R.string.rep_line_modes, hzList(info.supportedHz), TelemetryMonitor.hz(info.chosenHz)));
        line(sb, c.getString(R.string.rep_line_hz, TelemetryMonitor.hz(hz.min), TelemetryMonitor.hz(hz.max), hzChanges));
        if (s.displayed > 0) {
            line(sb, c.getString(R.string.rep_line_presented, num(s.displayedFps), s.repeated, s.dropped));
            line(sb, c.getString(R.string.rep_line_present_lat, ms(s.presentP50), ms(s.presentP95)));
        } else {
            line(sb, c.getString(R.string.rep_presented_na, s.dropped));
        }

        sb.append('\n');
        line(sb, c.getString(R.string.rep_section_decode));
        line(sb, c.getString(R.string.rep_line_decode, ms(s.decodeMean), ms(s.decodeP50), ms(s.decodeP95), ms(s.decodeP99), ms(s.decodeMax)));
        line(sb, c.getString(R.string.rep_line_host_lat, ms(s.hostMean), ms(s.hostMax)));
        line(sb, c.getString(R.string.rep_line_recoveries, s.recoveries));

        sb.append('\n');
        line(sb, c.getString(R.string.rep_section_system));
        line(sb, c.getString(R.string.rep_line_cpu, percent(cpu.mean()), percent(cpu.max)));
        line(sb, c.getString(R.string.rep_line_thermal, thermalName(c, maxThermal), severeSeconds));

        sb.append('\n');
        line(sb, c.getString(R.string.rep_section_anomalies));
        List<String> anomalies = anomalies(c, s, info);
        if (anomalies.isEmpty()) line(sb, c.getString(R.string.rep_no_anomalies));
        for (String a : anomalies) line(sb, "• " + a);
        return sb.toString().trim();
    }

    synchronized List<String> anomalies(Context c, StreamTelemetry.Snapshot s, Info info) {
        List<String> out = new ArrayList<>();
        if (s.lost > 0) out.add(c.getString(R.string.rep_anom_loss, s.lost, lossSeconds));
        if (poorWarnings > 0) out.add(c.getString(R.string.rep_anom_poor, poorWarnings));
        if (s.pauses > 0) out.add(c.getString(R.string.rep_anom_pauses, s.pauses, ms(s.maxGapMs)));
        if (lowFpsSeconds > 0) out.add(c.getString(R.string.rep_anom_low_fps, lowFpsSeconds, s.streamFps));
        if (s.recoveries > 0) out.add(c.getString(R.string.rep_anom_recoveries, s.recoveries));
        if (s.decoded > 0 && s.dropped > FRAME_ANOMALY_RATIO * s.decoded) {
            out.add(c.getString(R.string.rep_anom_dropped, s.dropped, pct(s.dropped, s.decoded)));
        }
        if (s.displayed > 0 && s.repeated > FRAME_ANOMALY_RATIO * s.displayed) {
            out.add(c.getString(R.string.rep_anom_repeated, s.repeated, pct(s.repeated, s.displayed + s.repeated)));
        }
        if (hzChanges > 0) out.add(c.getString(R.string.rep_anom_hz_changes, hzChanges));
        double shownHz = Double.isNaN(lastHz) ? info.chosenHz : lastHz;
        if (shownHz > 0 && s.streamFps > 0) {
            long r = Math.round(shownHz);
            // Como Game.isRefreshRateGoodMatch: múltiplo del FPS con 3 Hz de tolerancia
            if (r < s.streamFps - 3) {
                out.add(c.getString(R.string.rep_anom_hz_too_low, TelemetryMonitor.hz(shownHz), s.streamFps));
            } else if (r >= s.streamFps && r % s.streamFps > 3 && s.streamFps - r % s.streamFps > 3) {
                out.add(c.getString(R.string.rep_anom_hz_judder, TelemetryMonitor.hz(shownHz), s.streamFps));
            }
        }
        if (severeSeconds > 0) out.add(c.getString(R.string.rep_anom_thermal, severeSeconds));
        return out;
    }

    // ---------------------------------------------------------------- almacén local

    private static File dir(Context c) {
        return new File(c.getFilesDir(), DIR);
    }

    /** Guarda el informe y borra los más antiguos. Hace E/S: llamar fuera del hilo de UI. */
    public static void save(Context c, long timeMs, String text) throws IOException {
        File d = dir(c);
        if (!d.isDirectory() && !d.mkdirs()) throw new IOException(d.toString());
        Files.write(new File(d, timeMs + ".txt").toPath(), text.getBytes(StandardCharsets.UTF_8));
        File[] all = list(c);
        for (int i = KEEP; i < all.length; i++) {
            //noinspection ResultOfMethodCallIgnored
            all[i].delete();
        }
    }

    /** Informes guardados, el más reciente primero. */
    public static File[] list(Context c) {
        File[] files = dir(c).listFiles((d, name) -> name.endsWith(".txt"));
        if (files == null) return new File[0];
        // Nombre = instante en ms con el mismo número de cifras: el orden alfabético es el cronológico
        Arrays.sort(files, (a, b) -> b.getName().compareTo(a.getName()));
        return files;
    }

    public static String read(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    public static void deleteAll(Context c) {
        for (File f : list(c)) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    // ---------------------------------------------------------------- formato

    private static void line(StringBuilder sb, String s) {
        sb.append(s).append('\n');
    }

    private static String fmt(String f, Object... args) {
        return String.format(Locale.getDefault(), f, args);
    }

    private static String ms(double v) {
        return TelemetryMonitor.ms(v);
    }

    private static String num(double v) {
        return Double.isNaN(v) ? TelemetryMonitor.NA : fmt("%.1f", v);
    }

    private static String percent(double v) {
        return Double.isNaN(v) ? TelemetryMonitor.NA : fmt("%.1f %%", v);
    }

    static String pct(long part, long whole) {
        return whole <= 0 ? TelemetryMonitor.NA : fmt("%.2f %%", 100.0 * part / whole);
    }

    private static String orNa(String s) {
        return s == null || s.isEmpty() ? TelemetryMonitor.NA : s;
    }

    private static String date(long ms) {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(new java.util.Date(ms));
    }

    static String hzList(float[] rates) {
        if (rates == null || rates.length == 0) return TelemetryMonitor.NA;
        StringBuilder sb = new StringBuilder();
        for (float r : rates) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(fmt("%.0f", r));
        }
        return sb.append(" Hz").toString();
    }

    private static String thermalName(Context c, int status) {
        if (status < 0) return TelemetryMonitor.NA;
        String[] names = c.getResources().getStringArray(R.array.tel_thermal_states);
        return status < names.length ? names[status] : String.valueOf(status);
    }
}
