package com.limelight.pulsar.telemetry;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.MediaCodec;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.Process;
import android.util.Log;
import android.view.Display;

import com.limelight.R;
import com.limelight.binding.video.PerfOverlayListener;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.preferences.PreferenceConfiguration;

import java.util.Locale;

/**
 * Bucle de telemetría a 1 Hz en su propio hilo (prioridad baja): cierra la ventana del colector, muestrea el
 * sistema y formatea el panel. Así el hilo de decodificación no formatea texto.
 * También recibe los avisos de presentación de MediaCodec ({@link MediaCodec.OnFrameRenderedListener}).
 *
 * <p>En el panel: valor sin marca = medido; "≈" = estimado; "—" = no disponible.
 */
public final class TelemetryMonitor implements MediaCodec.OnFrameRenderedListener {

    static final String NA = "—";
    static final String EST = "≈";
    /** Línea por segundo en logcat (clave=valor) para medir A/B desde el PC: adb logcat -s PULSAR_TEL */
    static final String LOG_TAG = "PULSAR_TEL";

    private final Context context;
    private final StreamTelemetry telemetry;
    private final SessionReport report;
    private final PreferenceConfiguration prefs;
    private final PerfOverlayListener listener;
    private final Display display;
    private final PowerManager power;

    private HandlerThread thread;
    private volatile Handler handler;
    private long lastCpuMs, lastWallNs;

    // Registro de rendimiento: mejor ventana (menor decodificación media con los FPS pedidos)
    private double bestDecodeMs = Double.NaN;
    private String bestText = "";

    public TelemetryMonitor(Context context, StreamTelemetry telemetry, SessionReport report,
                            PreferenceConfiguration prefs, PerfOverlayListener listener, Display display) {
        this.context = context.getApplicationContext();
        this.telemetry = telemetry;
        this.report = report;
        this.prefs = prefs;
        this.listener = listener;
        this.display = display;
        this.power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
    }

    public synchronized void start() {
        if (thread != null) return;
        thread = new HandlerThread("PULSAR telemetría", Process.THREAD_PRIORITY_BACKGROUND);
        thread.start();
        handler = new Handler(thread.getLooper());
        lastCpuMs = Process.getElapsedCpuTime();
        lastWallNs = System.nanoTime();
        telemetry.takeWindow();
        handler.postDelayed(tick, 1000);
    }

    /**
     * Para el bucle y espera a que termine el tick en curso: hay que llamarlo antes de que moonlight-common-c
     * destruya el canal de control (el tick consulta el RTT de ENet).
     */
    public synchronized void stop() {
        if (thread == null) return;
        handler = null;
        thread.quitSafely();
        try {
            thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        thread = null;
    }

    /** Handler del hilo de telemetría, o null si está parado. */
    public Handler handler() {
        return handler;
    }

    @Override
    public void onFrameRendered(MediaCodec codec, long presentationTimeUs, long nanoTime) {
        telemetry.onDisplayed(presentationTimeUs, nanoTime);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            StreamTelemetry.Snapshot s = telemetry.takeWindow();
            SystemSample sys = sampleSystem();
            if (!Double.isNaN(sys.displayHz) && sys.displayHz > 0 && s.streamFps > 0) {
                telemetry.setExpectedFrameIntervalNs((long) Math.max(1e9 / s.streamFps, 1e9 / sys.displayHz));
            }

            // Consulta del RTT de ENet: barata (lee el estado del peer), así el informe de sesión siempre la tiene
            long rtt = MoonBridge.getEstimatedRttInfo();
            report.onSecond(s, sys.cpuPercent, sys.thermalStatus, sys.displayHz, rtt);

            boolean overlay = prefs.enablePerfOverlay;
            if (overlay || prefs.enablePerfLogging) {
                String full = formatFull(context, s, sys, rtt, MoonBridge.getPendingVideoFrames());
                if (prefs.enablePerfLogging) trackBest(s, full);
                Log.i(LOG_TAG, formatLogLine(s, sys, rtt, MoonBridge.getPendingVideoFrames()));
                if (overlay) listener.onPerfUpdate(prefs.enablePerfOverlayLite ? formatCompact(context, s, rtt) : full);
            }

            Handler h = handler;
            if (h != null) h.postDelayed(this, 1000);
        }
    };

    // ---------------------------------------------------------------- registro de rendimiento

    private synchronized void trackBest(StreamTelemetry.Snapshot s, String text) {
        if (s.streamFps <= 0 || Math.round(s.receivedFps) < s.streamFps || Double.isNaN(s.decodeMean)) return;
        if (Double.isNaN(bestDecodeMs) || s.decodeMean < bestDecodeMs) {
            bestDecodeMs = s.decodeMean;
            bestText = text;
        }
    }

    public synchronized boolean hasBestWindow() {
        return !Double.isNaN(bestDecodeMs);
    }

    /** Mejor decodificación media en ms, con punto decimal (se compara numéricamente en PerformanceDataTracker). */
    public synchronized String bestDecodeMs() {
        return String.format(Locale.US, "%.2f", bestDecodeMs);
    }

    public synchronized String bestWindowText() {
        return bestText;
    }

    // ---------------------------------------------------------------- sistema

    static final class SystemSample {
        double cpuPercent = Double.NaN;
        int cores = Runtime.getRuntime().availableProcessors();
        int thermalStatus = -1;
        double batteryC = Double.NaN;
        double displayHz = Double.NaN;
    }

    private SystemSample sampleSystem() {
        SystemSample sys = new SystemSample();

        // CPU del proceso: tiempo de CPU consumido / (tiempo real × núcleos)
        long cpuMs = Process.getElapsedCpuTime();
        long wallNs = System.nanoTime();
        double wallMs = (wallNs - lastWallNs) / 1e6;
        if (wallMs > 0) sys.cpuPercent = 100.0 * (cpuMs - lastCpuMs) / wallMs / sys.cores;
        lastCpuMs = cpuMs;
        lastWallNs = wallNs;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && power != null) {
            sys.thermalStatus = power.getCurrentThermalStatus();
        }

        Intent battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (battery != null) {
            int tenths = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
            if (tenths != Integer.MIN_VALUE) sys.batteryC = tenths / 10.0;
        }

        if (display != null) sys.displayHz = display.getRefreshRate();
        return sys;
    }

    // ---------------------------------------------------------------- formato

    static String formatFull(Context c, StreamTelemetry.Snapshot s, SystemSample sys, long rttInfo, int pendingFrames) {
        boolean displayedKnown = s.displayed > 0;
        String presented = displayedKnown ? num(s.displayedFps) : EST + num(s.renderedFps);
        String repeated = displayedKnown ? EST + s.repeated : NA;
        String thermal = NA;
        if (sys.thermalStatus >= 0) {
            String[] names = c.getResources().getStringArray(R.array.tel_thermal_states);
            thermal = sys.thermalStatus < names.length ? names[sys.thermalStatus] : String.valueOf(sys.thermalStatus);
        }
        String decoderState = s.recoveries == 0 ? c.getString(R.string.tel_decoder_ok)
                : c.getResources().getQuantityString(R.plurals.tel_decoder_recovered, (int) s.recoveries, (int) s.recoveries);

        StringBuilder sb = new StringBuilder(512);
        sb.append(c.getString(R.string.tel_line_stream, s.codec, s.width + "×" + s.height, s.streamFps, hz(sys.displayHz))).append('\n');
        sb.append(c.getString(R.string.tel_line_fps, num(s.receivedFps), num(s.decodedFps), presented)).append('\n');
        sb.append(c.getString(R.string.tel_line_frames, String.valueOf(s.lost), String.valueOf(s.dropped), repeated)).append('\n');
        sb.append(c.getString(R.string.tel_line_net, rtt(rttInfo), rttVar(rttInfo), ms(s.arrivalJitterMs))).append('\n');
        sb.append(c.getString(R.string.tel_line_video, mbps(s.bitrateMbps), NA)).append('\n');
        sb.append(c.getString(R.string.tel_line_host, ms(s.hostMean), ms(s.hostMax))).append('\n');
        sb.append(c.getString(R.string.tel_line_decode, ms(s.decodeP50), ms(s.decodeP95), ms(s.decodeP99))).append('\n');
        sb.append(c.getString(R.string.tel_line_present, ms(s.presentP50), ms(s.presentP95))).append('\n');
        sb.append(c.getString(R.string.tel_line_decoder, s.decoderName.isEmpty() ? NA : s.decoderName, decoderState,
                pendingFrames >= 0 ? String.valueOf(pendingFrames) : NA)).append('\n');
        sb.append(c.getString(R.string.tel_line_system,
                Double.isNaN(sys.cpuPercent) ? NA : c.getString(R.string.tel_cpu, String.format(Locale.getDefault(), "%.0f %%", sys.cpuPercent), sys.cores),
                thermal,
                Double.isNaN(sys.batteryC) ? NA : String.format(Locale.getDefault(), "%.1f °C", sys.batteryC))).append('\n');
        sb.append(c.getString(R.string.tel_legend));
        return sb.toString();
    }

    static String formatLogLine(StreamTelemetry.Snapshot s, SystemSample sys, long rttInfo, int pendingFrames) {
        return String.format(Locale.US,
                "res=%dx%d fps=%d hz=%.0f rx=%.1f dec=%.1f rend=%.1f disp=%.1f lost=%d lossEv=%d drop=%d rep=%d rec=%d " +
                        "d50=%.2f d95=%.2f d99=%.2f dmean=%.2f dmax=%.2f p50=%.2f p95=%.2f host=%.2f hostMax=%.2f " +
                        "reasm=%.2f jit=%.2f mbps=%.1f rtt=%d rttVar=%d pend=%d cpu=%.1f therm=%d batt=%.1f",
                s.width, s.height, s.streamFps, sys.displayHz, s.receivedFps, s.decodedFps, s.renderedFps, s.displayedFps,
                s.lost, s.lossEvents, s.dropped, s.repeated, s.recoveries,
                s.decodeP50, s.decodeP95, s.decodeP99, s.decodeMean, s.decodeMax, s.presentP50, s.presentP95,
                s.hostMean, s.hostMax, s.reassemblyMean, s.arrivalJitterMs, s.bitrateMbps,
                rttInfo < 0 ? -1 : rttInfo >>> 32, rttInfo < 0 ? -1 : rttInfo & 0xFFFFFFFFL, pendingFrames,
                sys.cpuPercent, sys.thermalStatus, sys.batteryC);
    }

    static String formatCompact(Context c, StreamTelemetry.Snapshot s, long rttInfo) {
        String fps = s.displayed > 0 ? num(s.displayedFps) : EST + num(s.renderedFps);
        return c.getString(R.string.tel_compact, rtt(rttInfo), ms(s.decodeP50), fps, String.valueOf(s.lost), mbps(s.bitrateMbps));
    }

    private static String num(double v) {
        return Double.isNaN(v) ? NA : String.format(Locale.getDefault(), "%.1f", v);
    }

    static String ms(double v) {
        return Double.isNaN(v) ? NA : String.format(Locale.getDefault(), "%.1f ms", v);
    }

    static String mbps(double v) {
        return Double.isNaN(v) ? NA : String.format(Locale.getDefault(), "%.1f Mbps", v);
    }

    static String hz(double v) {
        return Double.isNaN(v) || v <= 0 ? NA : String.format(Locale.getDefault(), "%.0f Hz", v);
    }

    // getEstimatedRttInfo: RTT en ms en los 32 bits altos, variación en los bajos; -1 = sin dato (ENet)
    private static String rtt(long info) {
        return info < 0 ? NA : (info >>> 32) + " ms";
    }

    private static String rttVar(long info) {
        return info < 0 ? NA : (info & 0xFFFFFFFFL) + " ms";
    }
}
