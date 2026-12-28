package com.iansantos.projectfpslegacy.ui;

import com.iansantos.projectfpslegacy.benchmark.BenchmarkStatus;
import com.iansantos.projectfpslegacy.diagnostics.AdaptiveChunkDispatchController;
import com.iansantos.projectfpslegacy.diagnostics.DiagnosticsService;
import com.iansantos.projectfpslegacy.diagnostics.FrameMetrics;
import com.iansantos.projectfpslegacy.diagnostics.MemorySnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Immutable, preformatted data displayed by the optional diagnostics HUD. */
public record LegacyHudSnapshot(List<String> lines) {
    public LegacyHudSnapshot {
        lines = List.copyOf(lines);
    }

    public static LegacyHudSnapshot from(
            DiagnosticsService.Report report,
            AdaptiveChunkDispatchController.Snapshot adaptive,
            BenchmarkStatus benchmark
    ) {
        List<String> lines = new ArrayList<>(8);
        lines.add("PROJECT FPS LEGACY");

        FrameMetrics frames = report.frameMetrics();
        if (frames.sampleCount() == 0) {
            lines.add("FPS: coletando amostras...");
            lines.add("Frametime: N/D");
        } else {
            lines.add(String.format(Locale.ROOT,
                    "FPS %.1f | 1%% Low %.1f",
                    frames.averageFps(), frames.onePercentLowFps()));
            lines.add(String.format(Locale.ROOT,
                    "Frame %.1f ms | P95 %.1f | P99 %.1f",
                    frames.averageFrameTimeMs(), frames.p95FrameTimeMs(), frames.p99FrameTimeMs()));
        }

        MemorySnapshot memory = report.memory();
        lines.add(String.format(Locale.ROOT,
                "Heap %s/%s MiB | CPU %s",
                formatMiB(memory.heapUsedMiB()),
                formatMiB(memory.heapMaxMiB()),
                memory.processCpuLoadText()));

        lines.add(String.format(Locale.ROOT,
                "Workers %s/%s | ativos %s | fila %s",
                formatCount(adaptive.targetConcurrentTasks()),
                formatCount(adaptive.maximumWorkers()),
                formatCount(adaptive.activeWorkers()),
                formatCount(adaptive.queuedExecutorTasks())));

        lines.add(String.format(Locale.ROOT,
                "Chunks %s | uploads %s | buffers %s",
                formatCount(adaptive.pendingChunkTasks()),
                formatCount(adaptive.pendingUploads()),
                formatCount(adaptive.freeBuffers())));

        lines.add("Controle: " + describeControlState(adaptive)
                + " | adiados " + adaptive.deferredDispatches());
        lines.add("Benchmark: " + benchmark.hudLabel());

        return new LegacyHudSnapshot(lines);
    }

    private static String describeControlState(AdaptiveChunkDispatchController.Snapshot adaptive) {
        if (!adaptive.enabled()) {
            return "DESATIVADO";
        }
        if (adaptive.uploadPressure()) {
            return "PRESSÃO DE UPLOAD";
        }
        if (!adaptive.available()) {
            return "VANILLA";
        }
        if (adaptive.targetConcurrentTasks() < adaptive.maximumWorkers()) {
            return "LIMITANDO";
        }
        return "NORMAL";
    }

    private static String formatMiB(double value) {
        return value < 0.0
                ? "N/D"
                : String.format(Locale.ROOT, "%.0f", value);
    }

    private static String formatCount(int value) {
        return value < 0 ? "N/D" : Integer.toString(value);
    }
}
