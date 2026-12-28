package com.iansantos.projectfpslegacy.visibility;

/**
 * Fixed-size recorder for vanilla Frustum.isVisible(Box) decisions observed
 * during the client render cycle. Client-render-thread only.
 */
public final class VisibilityFrameRecorder {
    private static final int CAPACITY = 1_200;

    private final long[] querySamples = new long[CAPACITY];
    private final long[] visibleSamples = new long[CAPACITY];
    private final long[] culledSamples = new long[CAPACITY];

    private int nextIndex;
    private int size;

    public void recordFrame(long queries, long visible, long culled) {
        if (queries < 0L || visible < 0L || culled < 0L || visible + culled != queries) {
            throw new IllegalArgumentException("Visibility counters must be non-negative and add up to queries");
        }

        querySamples[nextIndex] = queries;
        visibleSamples[nextIndex] = visible;
        culledSamples[nextIndex] = culled;

        nextIndex = (nextIndex + 1) % CAPACITY;
        if (size < CAPACITY) {
            size++;
        }
    }

    public VisibilityMetrics snapshot() {
        if (size == 0) {
            return VisibilityMetrics.empty();
        }

        long totalQueries = 0L;
        long totalVisible = 0L;
        long totalCulled = 0L;
        long maximumQueries = 0L;

        int start = (nextIndex - size + CAPACITY) % CAPACITY;
        for (int i = 0; i < size; i++) {
            int index = (start + i) % CAPACITY;
            long queries = querySamples[index];
            totalQueries += queries;
            totalVisible += visibleSamples[index];
            totalCulled += culledSamples[index];
            maximumQueries = Math.max(maximumQueries, queries);
        }

        double queryCount = totalQueries;
        double cullingRate = totalQueries == 0L
                ? 0.0
                : totalCulled * 100.0 / queryCount;

        return new VisibilityMetrics(
                size,
                totalQueries,
                totalVisible,
                totalCulled,
                queryCount / size,
                (double) totalVisible / size,
                (double) totalCulled / size,
                cullingRate,
                maximumQueries
        );
    }

    public void reset() {
        java.util.Arrays.fill(querySamples, 0L);
        java.util.Arrays.fill(visibleSamples, 0L);
        java.util.Arrays.fill(culledSamples, 0L);
        nextIndex = 0;
        size = 0;
    }
}
