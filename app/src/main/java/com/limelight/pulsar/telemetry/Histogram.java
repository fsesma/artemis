package com.limelight.pulsar.telemetry;

import java.util.Arrays;

/**
 * Histograma de cubos fijos de 0,1 ms entre 0 y 100 ms, más un cubo de desbordamiento.
 * Registrar no asigna memoria. No es thread-safe: lo protege {@link StreamTelemetry}.
 * La media y el máximo son exactos; los percentiles tienen la resolución del cubo (0,1 ms).
 */
final class Histogram {
    static final int BUCKET_US = 100;
    static final int BUCKETS = 1000;

    private final int[] counts = new int[BUCKETS + 1];
    long count;
    long sumUs;
    long maxUs;

    void addUs(long us) {
        if (us < 0) return;
        counts[(int) Math.min(us / BUCKET_US, BUCKETS)]++;
        count++;
        sumUs += us;
        if (us > maxUs) maxUs = us;
    }

    void clear() {
        Arrays.fill(counts, 0);
        count = sumUs = maxUs = 0;
    }

    double meanMs() {
        return count == 0 ? Double.NaN : sumUs / 1000.0 / count;
    }

    double maxMs() {
        return count == 0 ? Double.NaN : maxUs / 1000.0;
    }

    /** Percentil {@code p} (0–100) en ms: punto medio del cubo, sin pasar del máximo real. */
    double percentileMs(double p) {
        if (count == 0) return Double.NaN;
        long rank = Math.max(1, (long) Math.ceil(p / 100.0 * count));
        long acc = 0;
        for (int i = 0; i < BUCKETS; i++) {
            acc += counts[i];
            if (acc >= rank) return Math.min((i * BUCKET_US + BUCKET_US / 2) / 1000.0, maxMs());
        }
        return maxMs();
    }
}
