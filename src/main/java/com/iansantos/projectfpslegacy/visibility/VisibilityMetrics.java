package com.iansantos.projectfpslegacy.visibility;

/** Immutable summary of vanilla frustum visibility decisions. */
public record VisibilityMetrics(
        int sampleCount,
        long totalQueries,
        long totalVisible,
        long totalCulled,
        double averageQueriesPerFrame,
        double averageVisiblePerFrame,
        double averageCulledPerFrame,
        double cullingRatePercent,
        long maximumQueriesPerFrame
) {
    public static VisibilityMetrics empty() {
        return new VisibilityMetrics(0, 0L, 0L, 0L, 0.0, 0.0, 0.0, 0.0, 0L);
    }
}
