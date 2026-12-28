package com.iansantos.projectfpslegacy.diagnostics;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChunkPipelineDiagnosticsTest {
    @Test
    void recordsTimingForChunkPipelinePhases() {
        ChunkPipelineDiagnostics diagnostics = new ChunkPipelineDiagnostics();

        diagnostics.begin(ChunkPipelineDiagnostics.Phase.CHUNK_MESH_BUILD);
        diagnostics.end(ChunkPipelineDiagnostics.Phase.CHUNK_MESH_BUILD);

        var metrics = diagnostics.snapshot().get(
                ChunkPipelineDiagnostics.Phase.CHUNK_MESH_BUILD
        );

        assertEquals(1, metrics.calls());
        assertTrue(metrics.averageMs() >= 0.0);
        assertTrue(metrics.maximumMs() >= 0.0);
    }

    @Test
    void disabledTelemetryDoesNotRecordSamples() {
        ChunkPipelineDiagnostics diagnostics = new ChunkPipelineDiagnostics();
        diagnostics.setEnabled(false);

        diagnostics.begin(ChunkPipelineDiagnostics.Phase.CHUNK_UPLOAD_STAGE);
        diagnostics.end(ChunkPipelineDiagnostics.Phase.CHUNK_UPLOAD_STAGE);

        assertEquals(0, diagnostics.snapshot()
                .get(ChunkPipelineDiagnostics.Phase.CHUNK_UPLOAD_STAGE)
                .calls());
    }

    @Test
    void resetClearsAllPhaseCounters() {
        ChunkPipelineDiagnostics diagnostics = new ChunkPipelineDiagnostics();

        diagnostics.begin(ChunkPipelineDiagnostics.Phase.TASK_QUEUE_ENQUEUE);
        diagnostics.end(ChunkPipelineDiagnostics.Phase.TASK_QUEUE_ENQUEUE);
        diagnostics.reset();

        assertEquals(0, diagnostics.snapshot()
                .get(ChunkPipelineDiagnostics.Phase.TASK_QUEUE_ENQUEUE)
                .calls());
    }

    @Test
    void concurrentWorkerSamplesAreAggregatedSafely() throws Exception {
        ChunkPipelineDiagnostics diagnostics = new ChunkPipelineDiagnostics();
        List<Thread> workers = new ArrayList<>();

        for (int worker = 0; worker < 4; worker++) {
            Thread thread = new Thread(() -> {
                for (int i = 0; i < 500; i++) {
                    diagnostics.begin(ChunkPipelineDiagnostics.Phase.CHUNK_MESH_BUILD);
                    diagnostics.end(ChunkPipelineDiagnostics.Phase.CHUNK_MESH_BUILD);
                }
            });
            workers.add(thread);
            thread.start();
        }

        for (Thread worker : workers) {
            worker.join(5_000L);
            assertFalse(worker.isAlive(), "Worker thread did not finish in time");
        }

        assertEquals(2_000L, diagnostics.snapshot()
                .get(ChunkPipelineDiagnostics.Phase.CHUNK_MESH_BUILD)
                .calls());
    }
}
