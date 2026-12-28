package com.iansantos.projectfpslegacy.diagnostics;

import java.util.Arrays;

/** A bounded duration window. Synchronized because integrated-server samples
 * are written by the server thread and can be read by the client thread. */
public final class RollingDurationRecorder {
    private static final int CAPACITY = 1_200;
    private final long[] samples = new long[CAPACITY];
    private int nextIndex;
    private int size;

    public synchronized void record(long durationNanos) {
        if (durationNanos <= 0L) {
            return;
        }
        samples[nextIndex] = durationNanos;
        nextIndex = (nextIndex + 1) % CAPACITY;
        if (size < CAPACITY) {
            size++;
        }
    }

    public synchronized DurationMetrics snapshot() {
        if (size == 0) {
            return DurationMetrics.empty();
        }

        long[] ordered = new long[size];
        int start = (nextIndex - size + CAPACITY) % CAPACITY;
        double total = 0.0;
        long maximum = 0L;
        for (int i = 0; i < size; i++) {
            long value = samples[(start + i) % CAPACITY];
            ordered[i] = value;
            total += value;
            maximum = Math.max(maximum, value);
        }
        Arrays.sort(ordered);
        int p95Index = Math.max(0, Math.min(size - 1, (int) Math.ceil(size * 0.95) - 1));

        return new DurationMetrics(
                size,
                total / size / 1_000_000.0,
                ordered[p95Index] / 1_000_000.0,
                maximum / 1_000_000.0
        );
    }

    public synchronized void reset() {
        Arrays.fill(samples, 0L);
        nextIndex = 0;
        size = 0;
    }
}
