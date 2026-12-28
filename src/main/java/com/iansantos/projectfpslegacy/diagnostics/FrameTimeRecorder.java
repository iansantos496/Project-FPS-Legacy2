package com.iansantos.projectfpslegacy.diagnostics;

import java.util.Arrays;

/**
 * Fixed-size, client-thread-only rolling window of render-cycle wall-clock durations.
 * The recorder intentionally avoids allocation on the hot path.
 */
public final class FrameTimeRecorder {
    public static final FrameTimeRecorder INSTANCE = new FrameTimeRecorder();
    private static final int CAPACITY = 1_200;
    private static final double NANOS_PER_SECOND = 1_000_000_000.0;

    private final long[] samples = new long[CAPACITY];
    private int nextIndex;
    private int size;
    private volatile long smoothedFrameTimeNanos;

    private FrameTimeRecorder() {
    }

    public void record(long durationNanos) {
        if (durationNanos <= 0L) {
            return;
        }
        samples[nextIndex] = durationNanos;
        nextIndex = (nextIndex + 1) % CAPACITY;
        if (size < CAPACITY) {
            size++;
        }

        // Exponential moving average (alpha = 1/8), published for read-only
        // decisions made by the chunk scheduler. No allocation or locking.
        long previous = smoothedFrameTimeNanos;
        smoothedFrameTimeNanos = previous == 0L
                ? durationNanos
                : previous + ((durationNanos - previous) / 8L);
    }

    public long getSmoothedFrameTimeNanos() {
        return smoothedFrameTimeNanos;
    }

    public FrameMetrics snapshot() {
        if (size == 0) {
            return FrameMetrics.empty();
        }

        long[] ordered = copyChronological();
        double totalNanos = 0.0;
        for (long sample : ordered) {
            totalNanos += sample;
        }

        double averageNanos = totalNanos / size;
        double averageFps = NANOS_PER_SECOND / averageNanos;

        // Sort first: 1% Low must use the slowest samples, not merely the latest ones.
        Arrays.sort(ordered);
        int slowestCount = Math.max(1, (int) Math.ceil(size * 0.01));
        double slowestTotal = 0.0;
        for (int i = size - slowestCount; i < size; i++) {
            slowestTotal += ordered[i];
        }
        double onePercentLow = NANOS_PER_SECOND / (slowestTotal / slowestCount);

        double p95Ms = percentile(ordered, 0.95) / 1_000_000.0;
        double p99Ms = percentile(ordered, 0.99) / 1_000_000.0;

        return new FrameMetrics(
                size,
                averageFps,
                onePercentLow,
                averageNanos / 1_000_000.0,
                p95Ms,
                p99Ms
        );
    }

    public void reset() {
        Arrays.fill(samples, 0L);
        nextIndex = 0;
        size = 0;
        smoothedFrameTimeNanos = 0L;
    }

    private long[] copyChronological() {
        long[] ordered = new long[size];
        int start = (nextIndex - size + CAPACITY) % CAPACITY;
        for (int i = 0; i < size; i++) {
            ordered[i] = samples[(start + i) % CAPACITY];
        }
        return ordered;
    }

    private static long percentile(long[] sorted, double percentile) {
        int index = (int) Math.ceil(percentile * sorted.length) - 1;
        index = Math.max(0, Math.min(index, sorted.length - 1));
        return sorted[index];
    }
}
