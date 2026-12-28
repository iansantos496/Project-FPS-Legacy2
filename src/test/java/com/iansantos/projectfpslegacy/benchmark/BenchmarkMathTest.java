package com.iansantos.projectfpslegacy.benchmark;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BenchmarkMathTest {
    @Test
    void calculatesAverageAndTailMetricsFromFrameSamples() {
        long[] samples = {
                10_000_000L, 20_000_000L, 30_000_000L, 40_000_000L, 50_000_000L,
                60_000_000L, 70_000_000L, 80_000_000L, 90_000_000L, 100_000_000L
        };

        BenchmarkMath.Summary summary = BenchmarkMath.summarize(samples);

        assertEquals(10, summary.sampleCount());
        assertEquals(1_000_000_000.0 / 55_000_000.0, summary.averageFps(), 0.000001);
        assertEquals(10.0, summary.onePercentLowFps(), 0.000001);
        assertEquals(55.0, summary.averageFrameTimeMs(), 0.000001);
        assertEquals(100.0, summary.p95FrameTimeMs(), 0.000001);
        assertEquals(100.0, summary.p99FrameTimeMs(), 0.000001);
        assertEquals(100.0, summary.maximumFrameTimeMs(), 0.000001);
    }

    @Test
    void doesNotMutateOriginalSampleArray() {
        long[] samples = {30_000_000L, 10_000_000L, 20_000_000L};
        long[] original = samples.clone();

        BenchmarkMath.summarize(samples);

        assertArrayEquals(original, samples);
    }

    @Test
    void rejectsEmptyNullOrNonPositiveSamples() {
        assertThrows(IllegalArgumentException.class, () -> BenchmarkMath.summarize(new long[0]));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkMath.summarize(null));
        assertThrows(IllegalArgumentException.class,
                () -> BenchmarkMath.summarize(new long[]{10_000_000L, 0L}));
    }
}
