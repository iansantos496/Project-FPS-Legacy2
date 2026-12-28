package com.iansantos.projectfpslegacy.ui;

import com.iansantos.projectfpslegacy.diagnostics.AdaptiveChunkDispatchController;
import com.iansantos.projectfpslegacy.diagnostics.DiagnosticsService;
import com.iansantos.projectfpslegacy.diagnostics.DurationMetrics;
import com.iansantos.projectfpslegacy.diagnostics.FrameMetrics;
import com.iansantos.projectfpslegacy.diagnostics.MemorySnapshot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LegacyHudSnapshotTest {
    private static DiagnosticsService.Report report() {
        return new DiagnosticsService.Report(
                new FrameMetrics(120, 60.0, 48.0, 16.67, 20.0, 24.0),
                DurationMetrics.empty(),
                DurationMetrics.empty(),
                new MemorySnapshot(
                        512.0, 768.0, 4096.0, 128.0,
                        -1L, -1L, 0L, 0L, 0.65, 0.72, 18
                )
        );
    }

    private static AdaptiveChunkDispatchController.Snapshot adaptive(
            boolean enabled,
            int target,
            int maximum,
            boolean uploadPressure
    ) {
        return new AdaptiveChunkDispatchController.Snapshot(
                enabled,
                maximum,
                target,
                2,
                1,
                16_670_000L,
                4L,
                3,
                8,
                1,
                uploadPressure
        );
    }

    @Test
    void formatsCorePerformanceMetricsForTheHud() {
        LegacyHudSnapshot snapshot = LegacyHudSnapshot.from(
                report(),
                adaptive(true, 3, 4, false)
        );

        assertEquals(7, snapshot.lines().size());
        assertEquals("PROJECT FPS LEGACY", snapshot.lines().get(0));
        assertTrue(snapshot.lines().get(1).contains("FPS 60.0"));
        assertTrue(snapshot.lines().get(1).contains("1% Low 48.0"));
        assertTrue(snapshot.lines().get(3).contains("Heap 512/4096 MiB"));
        assertTrue(snapshot.lines().get(3).contains("CPU 65.0%"));
        assertTrue(snapshot.lines().get(6).contains("LIMITANDO"));
    }

    @Test
    void indicatesUploadBackPressure() {
        LegacyHudSnapshot snapshot = LegacyHudSnapshot.from(
                report(),
                adaptive(true, 4, 4, true)
        );

        assertTrue(snapshot.lines().get(6).contains("PRESSÃO DE UPLOAD"));
    }

    @Test
    void indicatesVanillaModeWhenAdaptiveExecutorIsUnavailable() {
        var unavailable = new AdaptiveChunkDispatchController.Snapshot(
                true, -1, -1, -1, -1, 0L, 0L, -1, -1, -1, false
        );

        LegacyHudSnapshot snapshot = LegacyHudSnapshot.from(report(), unavailable);

        assertTrue(snapshot.lines().get(6).contains("VANILLA"));
        assertTrue(snapshot.lines().get(4).contains("N/D"));
    }
}
