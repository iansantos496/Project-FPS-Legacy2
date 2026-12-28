package com.iansantos.projectfpslegacy.diagnostics;

public record FrameMetrics(
        int sampleCount,
        double averageFps,
        double onePercentLowFps,
        double averageFrameTimeMs,
        double p95FrameTimeMs,
        double p99FrameTimeMs
) {
    public static FrameMetrics empty() {
        return new FrameMetrics(0, 0.0, 0.0, 0.0, 0.0, 0.0);
    }
}
