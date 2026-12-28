package com.iansantos.projectfpslegacy.diagnostics;

public record DurationMetrics(
        int sampleCount,
        double averageMs,
        double p95Ms,
        double maxMs
) {
    public static DurationMetrics empty() {
        return new DurationMetrics(0, 0.0, 0.0, 0.0);
    }
}
