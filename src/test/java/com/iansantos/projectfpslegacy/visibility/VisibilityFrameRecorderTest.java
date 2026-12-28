package com.iansantos.projectfpslegacy.visibility;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VisibilityFrameRecorderTest {
    @Test
    void aggregatesVisibleAndCulledDecisionsAcrossFrames() {
        VisibilityFrameRecorder recorder = new VisibilityFrameRecorder();

        recorder.recordFrame(10, 6, 4);
        recorder.recordFrame(20, 5, 15);

        VisibilityMetrics metrics = recorder.snapshot();

        assertEquals(2, metrics.sampleCount());
        assertEquals(30, metrics.totalQueries());
        assertEquals(11, metrics.totalVisible());
        assertEquals(19, metrics.totalCulled());
        assertEquals(15.0, metrics.averageQueriesPerFrame());
        assertEquals(5.5, metrics.averageVisiblePerFrame());
        assertEquals(9.5, metrics.averageCulledPerFrame());
        assertEquals(19.0 / 30.0 * 100.0, metrics.cullingRatePercent(), 0.000001);
        assertEquals(20, metrics.maximumQueriesPerFrame());
    }

    @Test
    void retainsOnlyTheMostRecentTwelveHundredFrames() {
        VisibilityFrameRecorder recorder = new VisibilityFrameRecorder();

        for (int i = 1; i <= 1_201; i++) {
            recorder.recordFrame(i, i, 0);
        }

        VisibilityMetrics metrics = recorder.snapshot();

        assertEquals(1_200, metrics.sampleCount());
        assertEquals(601.5, metrics.averageQueriesPerFrame());
        assertEquals(1_201, metrics.maximumQueriesPerFrame());
        assertEquals(0.0, metrics.cullingRatePercent());
    }

    @Test
    void supportsFramesWithoutFrustumQueries() {
        VisibilityFrameRecorder recorder = new VisibilityFrameRecorder();
        recorder.recordFrame(0, 0, 0);

        VisibilityMetrics metrics = recorder.snapshot();

        assertEquals(1, metrics.sampleCount());
        assertEquals(0.0, metrics.averageQueriesPerFrame());
        assertEquals(0.0, metrics.cullingRatePercent());
    }

    @Test
    void rejectsInconsistentCounters() {
        VisibilityFrameRecorder recorder = new VisibilityFrameRecorder();

        assertThrows(IllegalArgumentException.class, () -> recorder.recordFrame(4, 2, 1));
        assertThrows(IllegalArgumentException.class, () -> recorder.recordFrame(-1, 0, 0));
    }
}
