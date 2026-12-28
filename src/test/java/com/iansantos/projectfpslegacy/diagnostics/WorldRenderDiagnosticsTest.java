package com.iansantos.projectfpslegacy.diagnostics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorldRenderDiagnosticsTest {
    @Test
    void recordsMethodAndIntervalDurationsOnlyWhenEnabled() {
        WorldRenderDiagnostics diagnostics = WorldRenderDiagnostics.INSTANCE;
        diagnostics.setEnabled(false);
        diagnostics.beginFrame();

        long ignored = diagnostics.startMethod();
        diagnostics.endMethod(WorldRenderDiagnostics.Phase.ENTITY_STATE_EXTRACTION, ignored);

        diagnostics.setEnabled(true);
        diagnostics.beginFrame();

        long start = diagnostics.startMethod();
        diagnostics.endMethod(WorldRenderDiagnostics.Phase.ENTITY_STATE_EXTRACTION, start);

        diagnostics.beginInterval(WorldRenderDiagnostics.Phase.MAIN_WORLD_DRAW_PASS);
        diagnostics.endInterval(WorldRenderDiagnostics.Phase.MAIN_WORLD_DRAW_PASS);
        diagnostics.endFrame();

        var snapshot = diagnostics.snapshot();
        assertTrue(snapshot.enabled());
        assertEquals(1, snapshot.recordedFrames());
        assertEquals(1, snapshot.get(WorldRenderDiagnostics.Phase.ENTITY_STATE_EXTRACTION).calls());
        assertEquals(1, snapshot.get(WorldRenderDiagnostics.Phase.MAIN_WORLD_DRAW_PASS).calls());
        assertTrue(snapshot.get(WorldRenderDiagnostics.Phase.ENTITY_STATE_EXTRACTION).averageActiveMs() >= 0.0);

        diagnostics.setEnabled(false);
    }

    @Test
    void resetClearsTheRollingWindow() {
        WorldRenderDiagnostics diagnostics = WorldRenderDiagnostics.INSTANCE;
        diagnostics.setEnabled(true);
        diagnostics.beginFrame();
        long start = diagnostics.startMethod();
        diagnostics.endMethod(WorldRenderDiagnostics.Phase.WORLD_RENDER_TOTAL, start);
        diagnostics.endFrame();

        assertEquals(1, diagnostics.snapshot().recordedFrames());

        diagnostics.reset();
        assertEquals(0, diagnostics.snapshot().recordedFrames());
        diagnostics.setEnabled(false);
    }

    @Test
    void rollingWindowNeverExceedsTwelveHundredFrames() {
        WorldRenderDiagnostics diagnostics = WorldRenderDiagnostics.INSTANCE;
        diagnostics.setEnabled(true);
        for (int i = 0; i < 1_205; i++) {
            diagnostics.beginFrame();
            long start = diagnostics.startMethod();
            diagnostics.endMethod(WorldRenderDiagnostics.Phase.WORLD_RENDER_TOTAL, start);
            diagnostics.endFrame();
        }

        assertEquals(1_200, diagnostics.snapshot().recordedFrames());
        diagnostics.setEnabled(false);
    }
}
