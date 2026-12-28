package com.iansantos.projectfpslegacy.benchmark;

import com.iansantos.projectfpslegacy.diagnostics.AdaptiveChunkDispatchController;
import com.iansantos.projectfpslegacy.diagnostics.ChunkPipelineDiagnostics;
import com.iansantos.projectfpslegacy.diagnostics.WorldRenderDiagnostics;
import com.iansantos.projectfpslegacy.visibility.VisibilityDiagnostics;
import com.iansantos.projectfpslegacy.visibility.VisibilityMetrics;

import java.util.List;

/** Immutable diagnostics captured at the end of a benchmark window. */
public record BenchmarkTelemetrySnapshot(
        WorldRenderDiagnostics.Snapshot worldRender,
        ChunkPipelineDiagnostics.Snapshot chunkPipeline,
        ChunkPipelineDiagnostics.QueueSnapshot chunkQueue,
        VisibilityDiagnostics.Snapshot visibility,
        AdaptiveChunkDispatchController.Snapshot adaptive
) {
    public BenchmarkTelemetrySnapshot {
        if (worldRender == null || chunkPipeline == null || chunkQueue == null
                || visibility == null || adaptive == null) {
            throw new IllegalArgumentException("All benchmark telemetry snapshots are required");
        }
    }

    public static BenchmarkTelemetrySnapshot capture() {
        return new BenchmarkTelemetrySnapshot(
                WorldRenderDiagnostics.INSTANCE.snapshot(),
                ChunkPipelineDiagnostics.INSTANCE.snapshot(),
                ChunkPipelineDiagnostics.INSTANCE.queueSnapshot(),
                VisibilityDiagnostics.INSTANCE.snapshot(),
                ChunkPipelineDiagnostics.INSTANCE.adaptiveSnapshot()
        );
    }

    public List<WorldRenderDiagnostics.PhaseMetrics> worldRenderPhases() {
        return worldRender.phases();
    }

    public List<ChunkPipelineDiagnostics.PhaseMetrics> chunkPhases() {
        return chunkPipeline.phases();
    }

    public VisibilityMetrics visibilityMetrics() {
        return visibility.metrics();
    }
}
