package com.limelight.pulsar.telemetry;

/**
 * Colector de telemetría de vídeo de una sesión de transmisión.
 *
 * <p>Registran varios hilos: entrada de red ({@code submitDecodeUnit}), renderizado, Choreographer y los
 * avisos de MediaCodec. Cada registro suma unos pocos contadores bajo un único monitor y no asigna memoria.
 * Todo se acumula a la vez en la ventana actual (se reinicia con cada {@link #takeWindow}) y en la sesión.
 *
 * <p>ponytail: un lock global basta a ~1000 eventos/s; contadores atómicos por campo solo si el perfilado
 * lo señala algún día.
 */
public final class StreamTelemetry {

    /** Contadores de una ventana o de la sesión completa. */
    private static final class Counters {
        long received, decoded, rendered, displayed, dropped, lost, lossEvents, repeated, recoveries;
        long bytes;
        long reassemblyMsSum, reassemblyN;
        long arrivalN;
        double arrivalSumUs, arrivalSumSqUs;
        long maxGapUs, pauses;
        final Histogram decode = new Histogram();
        final Histogram present = new Histogram();
        final Histogram host = new Histogram();

        void clear() {
            received = decoded = rendered = displayed = dropped = lost = lossEvents = repeated = recoveries = 0;
            bytes = reassemblyMsSum = reassemblyN = arrivalN = maxGapUs = pauses = 0;
            arrivalSumUs = arrivalSumSqUs = 0;
            decode.clear();
            present.clear();
            host.clear();
        }
    }

    /** Hueco entre fotogramas completos a partir del cual se cuenta una pausa de vídeo. */
    static final long PAUSE_US = 500_000;

    // Anillo PTS -> instante de entrada al decodificador / de salida. 64 entradas = medio segundo a 120 FPS.
    private static final int RING = 64;
    private final long[] ringPts = new long[RING];
    private final long[] ringEnqNs = new long[RING];
    private final long[] ringDeqNs = new long[RING];
    private int ringHead;

    private final Counters window = new Counters();
    private final Counters session = new Counters();
    private long windowStartNs;
    private long sessionStartNs;
    private long lastArrivalNs;
    private long lastDisplayNs;
    private long expectedFrameIntervalNs;

    private volatile String decoderName = "";
    private volatile String codec = "";
    private volatile int width, height, streamFps;

    public StreamTelemetry() {
        long now = System.nanoTime();
        windowStartNs = sessionStartNs = now;
        java.util.Arrays.fill(ringPts, Long.MIN_VALUE);
    }

    // ---------------------------------------------------------------- configuración

    public void setStreamInfo(String codec, int width, int height, int fps) {
        this.codec = codec;
        this.width = width;
        this.height = height;
        this.streamFps = fps;
        synchronized (this) {
            if (expectedFrameIntervalNs == 0 && fps > 0) expectedFrameIntervalNs = 1_000_000_000L / fps;
        }
    }

    public void setDecoderName(String name) {
        decoderName = name != null ? name : "";
    }

    /** Intervalo mínimo esperado entre fotogramas en pantalla: max(periodo del stream, periodo de refresco). */
    public synchronized void setExpectedFrameIntervalNs(long ns) {
        expectedFrameIntervalNs = ns;
    }

    public int getStreamFps() {
        return streamFps;
    }

    // ---------------------------------------------------------------- registro

    /** Fotograma completo recibido de la red y entregado al decodificador. */
    public synchronized void onFrameReceived(int bytes, int hostLatency01ms, long reassemblyMs, long nowNs) {
        window.received++;
        session.received++;
        window.bytes += bytes;
        session.bytes += bytes;
        if (hostLatency01ms > 0) {
            window.host.addUs(hostLatency01ms * 100L);
            session.host.addUs(hostLatency01ms * 100L);
        }
        if (reassemblyMs >= 0 && reassemblyMs < 1000) {
            window.reassemblyMsSum += reassemblyMs;
            window.reassemblyN++;
            session.reassemblyMsSum += reassemblyMs;
            session.reassemblyN++;
        }
        if (lastArrivalNs != 0) {
            long gapUs = (nowNs - lastArrivalNs) / 1000;
            if (gapUs > window.maxGapUs) window.maxGapUs = gapUs;
            if (gapUs > session.maxGapUs) session.maxGapUs = gapUs;
            if (gapUs >= PAUSE_US) {
                window.pauses++;
                session.pauses++;
            }
            double us = gapUs;
            if (us > 0 && us < 1_000_000) {
                window.arrivalN++;
                window.arrivalSumUs += us;
                window.arrivalSumSqUs += us * us;
            }
        }
        lastArrivalNs = nowNs;
    }

    /** Huecos en la numeración de fotogramas: perdidos por la red. */
    public synchronized void onFramesLost(int count) {
        if (count <= 0) return;
        window.lost += count;
        session.lost += count;
        window.lossEvents++;
        session.lossEvents++;
    }

    public synchronized void onEnqueue(long ptsUs, long enqueueNs) {
        int i = ringHead;
        ringHead = (ringHead + 1) % RING;
        ringPts[i] = ptsUs;
        ringEnqNs[i] = enqueueNs;
        ringDeqNs[i] = 0;
    }

    /** Búfer de salida obtenido del decodificador. */
    public synchronized void onDecoded(long ptsUs, long nowNs) {
        window.decoded++;
        session.decoded++;
        int i = find(ptsUs);
        if (i >= 0 && ringDeqNs[i] == 0) {
            ringDeqNs[i] = nowNs;
            long us = (nowNs - ringEnqNs[i]) / 1000;
            window.decode.addUs(us);
            session.decode.addUs(us);
        }
    }

    /** Búfer liberado para mostrarse (releaseOutputBuffer con render). */
    public synchronized void onRendered() {
        window.rendered++;
        session.rendered++;
    }

    /** Búfer liberado sin mostrarse. */
    public synchronized void onDropped() {
        window.dropped++;
        session.dropped++;
    }

    public synchronized void onCodecRecovery() {
        window.recoveries++;
        session.recoveries++;
    }

    /** Aviso de MediaCodec: el fotograma llegó a la superficie en {@code renderNs} (reloj de System.nanoTime). */
    public synchronized void onDisplayed(long ptsUs, long renderNs) {
        window.displayed++;
        session.displayed++;
        int i = find(ptsUs);
        if (i >= 0 && ringDeqNs[i] != 0) {
            long us = (renderNs - ringDeqNs[i]) / 1000;
            window.present.addUs(us);
            session.present.addUs(us);
        }
        if (lastDisplayNs != 0 && expectedFrameIntervalNs > 0) {
            long gap = renderNs - lastDisplayNs;
            if (gap * 2 > expectedFrameIntervalNs * 3) {
                long extra = Math.round((double) gap / expectedFrameIntervalNs) - 1;
                window.repeated += extra;
                session.repeated += extra;
            }
        }
        if (renderNs > lastDisplayNs) lastDisplayNs = renderNs;
    }

    private int find(long ptsUs) {
        for (int n = 1; n <= RING; n++) {
            int i = (ringHead - n + RING) % RING;
            if (ringPts[i] == ptsUs) return i;
        }
        return -1;
    }

    // ---------------------------------------------------------------- lectura

    /** Métricas de la ventana actual; la ventana se reinicia. */
    public synchronized Snapshot takeWindow() {
        long now = System.nanoTime();
        Snapshot s = snapshot(window, now - windowStartNs);
        window.clear();
        windowStartNs = now;
        return s;
    }

    /** Métricas acumuladas de toda la sesión. */
    public synchronized Snapshot sessionSnapshot() {
        return snapshot(session, System.nanoTime() - sessionStartNs);
    }

    private Snapshot snapshot(Counters c, long elapsedNs) {
        Snapshot s = new Snapshot();
        s.seconds = elapsedNs / 1e9;
        s.codec = codec;
        s.decoderName = decoderName;
        s.width = width;
        s.height = height;
        s.streamFps = streamFps;
        s.received = c.received;
        s.decoded = c.decoded;
        s.rendered = c.rendered;
        s.displayed = c.displayed;
        s.dropped = c.dropped;
        s.lost = c.lost;
        s.lossEvents = c.lossEvents;
        s.repeated = c.repeated;
        s.recoveries = c.recoveries;
        s.pauses = c.pauses;
        s.maxGapMs = c.maxGapUs == 0 ? Double.NaN : c.maxGapUs / 1000.0;
        double secs = Math.max(s.seconds, 1e-3);
        s.receivedFps = c.received / secs;
        s.decodedFps = c.decoded / secs;
        s.renderedFps = c.rendered / secs;
        s.displayedFps = c.displayed / secs;
        s.bitrateMbps = c.bytes * 8 / secs / 1e6;
        s.decodeP50 = c.decode.percentileMs(50);
        s.decodeP95 = c.decode.percentileMs(95);
        s.decodeP99 = c.decode.percentileMs(99);
        s.decodeMean = c.decode.meanMs();
        s.decodeMax = c.decode.maxMs();
        s.presentP50 = c.present.percentileMs(50);
        s.presentP95 = c.present.percentileMs(95);
        s.presentMean = c.present.meanMs();
        s.hostMean = c.host.meanMs();
        s.hostMax = c.host.maxMs();
        s.reassemblyMean = c.reassemblyN == 0 ? Double.NaN : (double) c.reassemblyMsSum / c.reassemblyN;
        if (c.arrivalN >= 2) {
            double mean = c.arrivalSumUs / c.arrivalN;
            double var = Math.max(0, c.arrivalSumSqUs / c.arrivalN - mean * mean);
            s.arrivalJitterMs = Math.sqrt(var) / 1000.0;
        } else {
            s.arrivalJitterMs = Double.NaN;
        }
        return s;
    }

    /** Copia inmutable de las métricas. Tiempos en ms; NaN = sin muestras. */
    public static final class Snapshot {
        public double seconds;
        public String codec, decoderName;
        public int width, height, streamFps;
        /** Contadores de fotogramas. "rendered" = liberados para mostrarse; "displayed" = confirmados por MediaCodec. */
        public long received, decoded, rendered, displayed, dropped, lost, lossEvents, repeated, recoveries;
        public double receivedFps, decodedFps, renderedFps, displayedFps;
        /** Bitrate de vídeo recibido (carga útil de los fotogramas). */
        public double bitrateMbps;
        /** Entrada al decodificador → búfer de salida disponible. */
        public double decodeP50, decodeP95, decodeP99, decodeMean, decodeMax;
        /** Búfer de salida disponible → fotograma en la superficie (aviso de MediaCodec). */
        public double presentP50, presentP95, presentMean;
        /** Procesamiento en el host, informado por el servidor. */
        public double hostMean, hostMax;
        /** Primer paquete recibido → fotograma completo entregado (resolución de 1 ms, moonlight-common-c). */
        public double reassemblyMean;
        /** Desviación típica del intervalo entre llegadas de fotogramas completos. */
        public double arrivalJitterMs;
        /** Mayor hueco entre fotogramas completos y huecos de al menos {@link #PAUSE_US}. */
        public double maxGapMs;
        public long pauses;
    }
}
