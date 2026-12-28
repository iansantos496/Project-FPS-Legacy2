package com.iansantos.projectfpslegacy.benchmark;

import java.util.Arrays;

/** Pure calculations used by the offline benchmark report writer. */
public final class BenchmarkMath {
    private static final double NANOS_PER_SECOND = 1_000_000_000.0;

    private BenchmarkMath() {
    }

    public static Summary summarize(long[] frameTimesNanos) {
        if (frameTimesNanos == null || frameTimesNanos.length == 0) {
            throw new IllegalArgumentException("At least one frame sample is required");
        }

        long[] sorted = Arrays.copyOf(frameTimesNanos, frameTimesNanos.length);
        for (long sample : sorted) {
            if (sample <= 0L) {
                throw new IllegalArgumentException("Frame samples must be positive");
            }
        }
        Arrays.sort(sorted);

        double totalNanos = 0.0;
        for (long sample : sorted) {
            totalNanos += sample;
        }

        double averageNanos = totalNanos / sorted.length;
        int slowestCount = Math.max(1, (int) Math.ceil(sorted.length * 0.01));
        double slowestTotalNanos = 0.0;
        for (int i = sorted.length - slowestCount; i < sorted.length; i++) {
            slowestTotalNanos += sorted[i];
        }

        return new Summary(
                sorted.length,
                NANOS_PER_SECOND / averageNanos,
                NANOS_PER_SECOND / (slowestTotalNanos / slowestCount),
                averageNanos / 1_000_000.0,
                percentile(sorted, 0.95) / 1_000_000.0,
                percentile(sorted, 0.99) / 1_000_000.0,
                sorted[sorted.length - 1] / 1_000_000.0
        );
    }

    private static long percentile(long[] sorted, double percentile) {
        int index = (int) Math.ceil(percentile * sorted.length) - 1;
        index = Math.max(0, Math.min(index, sorted.length - 1));
        return sorted[index];
    }

    public record Summary(
            int sampleCount,
            double averageFps,
            double onePercentLowFps,
            double averageFrameTimeMs,
            double p95FrameTimeMs,
            double p99FrameTimeMs,
            double maximumFrameTimeMs
    ) {
    }
}
