package com.iansantos.projectfpslegacy.benchmark;

import com.iansantos.projectfpslegacy.ProjectFpsLegacyClient;
import com.iansantos.projectfpslegacy.diagnostics.DiagnosticsService;
import com.iansantos.projectfpslegacy.diagnostics.DiagnosticsService.Report;
import com.iansantos.projectfpslegacy.diagnostics.MemorySnapshot;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Fixed-duration benchmark capture. Frame samples are recorded into a preallocated
 * primitive array on the client thread. Summary calculation and CSV disk I/O happen
 * on a dedicated writer thread after the capture ends.
 */
public final class LegacyBenchmarkService {
    public static final LegacyBenchmarkService INSTANCE = new LegacyBenchmarkService();

    public static final int WARMUP_SECONDS = 10;
    public static final int MEASUREMENT_SECONDS = 60;
    private static final int MAX_FRAME_SAMPLES = 65_536;
    private static final long SECOND_NANOS = 1_000_000_000L;
    private static final DateTimeFormatter FILE_TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS", Locale.ROOT);

    private final long[] frameSamples = new long[MAX_FRAME_SAMPLES];
    private final ExecutorService writerExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "ProjectFPSLegacy-BenchmarkWriter");
        // A completed benchmark must finish writing even if Minecraft closes immediately.
        thread.setDaemon(false);
        return thread;
    });

    private volatile BenchmarkStatus.State state = BenchmarkStatus.State.IDLE;
    private volatile int capturedFrames;
    private volatile int droppedFrames;
    private volatile int secondsRemaining;
    private volatile String outputPath = "";
    private volatile String error = "";
    private BenchmarkEnvironment environment;

    private long warmupEndNanos;
    private long measurementEndNanos;

    private LegacyBenchmarkService() {
    }

    /**
     * F6 starts a benchmark or cancels an active warm-up/capture.
     * A saved/failed/cancelled session can be restarted with F6.
     */
    public void toggle(MinecraftClient client) {
        if (client == null || client.player == null || client.world == null) {
            return;
        }

        if (state == BenchmarkStatus.State.WARMUP || state == BenchmarkStatus.State.RECORDING) {
            state = BenchmarkStatus.State.CANCELLED;
            secondsRemaining = 0;
            capturedFrames = 0;
            droppedFrames = 0;
            client.player.sendMessage(Text.literal(
                    "[Project FPS Legacy] Benchmark cancelado; nenhum CSV foi salvo."
            ), true);
            return;
        }

        if (state == BenchmarkStatus.State.SAVING) {
            client.player.sendMessage(Text.literal(
                    "[Project FPS Legacy] O relatório anterior ainda está sendo salvo."
            ), true);
            return;
        }

        Arrays.fill(frameSamples, 0L);
        capturedFrames = 0;
        droppedFrames = 0;
        outputPath = "";
        error = "";
        environment = BenchmarkEnvironment.capture(client);
        secondsRemaining = WARMUP_SECONDS;
        warmupEndNanos = System.nanoTime() + WARMUP_SECONDS * SECOND_NANOS;
        measurementEndNanos = 0L;
        state = BenchmarkStatus.State.WARMUP;

        client.player.sendMessage(Text.literal(
                "[Project FPS Legacy] Benchmark iniciado: aquecimento de 10 s, seguido de 60 s de medição."
        ), true);
    }

    /** Called once per client tick. */
    public void tick(MinecraftClient client) {
        long now = System.nanoTime();

        if (state == BenchmarkStatus.State.WARMUP) {
            long remaining = warmupEndNanos - now;
            secondsRemaining = (int) Math.max(0L, (remaining + SECOND_NANOS - 1L) / SECOND_NANOS);
            if (remaining <= 0L) {
                capturedFrames = 0;
                droppedFrames = 0;
                measurementEndNanos = now + MEASUREMENT_SECONDS * SECOND_NANOS;
                secondsRemaining = MEASUREMENT_SECONDS;
                state = BenchmarkStatus.State.RECORDING;

                if (client != null && client.player != null) {
                    client.player.sendMessage(Text.literal(
                            "[Project FPS Legacy] Medição iniciada; mantenha a mesma posição e configurações."
                    ), true);
                }
            }
            return;
        }

        if (state == BenchmarkStatus.State.RECORDING) {
            long remaining = measurementEndNanos - now;
            secondsRemaining = (int) Math.max(0L, (remaining + SECOND_NANOS - 1L) / SECOND_NANOS);
            if (remaining <= 0L) {
                finishCapture();
            }
        }
    }

    /**
     * Called from the end of the client's render method. No allocation, locks,
     * logging, filesystem access or formatting occurs on this hot path.
     */
    public void recordFrame(long frameTimeNanos) {
        if (state != BenchmarkStatus.State.RECORDING || frameTimeNanos <= 0L) {
            return;
        }

        int index = capturedFrames;
        if (index < MAX_FRAME_SAMPLES) {
            frameSamples[index] = frameTimeNanos;
            capturedFrames = index + 1;
        } else {
            droppedFrames++;
        }
    }

    private void finishCapture() {
        int sampleCount = capturedFrames;
        if (sampleCount == 0) {
            state = BenchmarkStatus.State.FAILED;
            error = "Nenhum quadro foi capturado";
            return;
        }

        long[] immutableSamples = Arrays.copyOf(frameSamples, sampleCount);
        int overflowCount = droppedFrames;
        Report report = DiagnosticsService.INSTANCE.createReport();
        BenchmarkEnvironment capturedEnvironment = environment;
        BenchmarkTelemetrySnapshot telemetry = BenchmarkTelemetrySnapshot.capture();
        state = BenchmarkStatus.State.SAVING;
        secondsRemaining = 0;

        try {
            writerExecutor.execute(() -> writeReport(immutableSamples, overflowCount, report, capturedEnvironment, telemetry));
        } catch (RejectedExecutionException exception) {
            error = "Executor de gravação encerrado";
            state = BenchmarkStatus.State.FAILED;
        }
    }

    private void writeReport(
            long[] samples,
            int overflowCount,
            Report diagnostics,
            BenchmarkEnvironment environment,
            BenchmarkTelemetrySnapshot telemetry
    ) {
        try {
            BenchmarkMath.Summary summary = BenchmarkMath.summarize(samples);
            MemorySnapshot memory = diagnostics.memory();

            Path outputDirectory = FabricLoader.getInstance()
                    .getGameDir()
                    .resolve("projectfpslegacy")
                    .resolve("benchmarks");
            Files.createDirectories(outputDirectory);

            String timestamp = LocalDateTime.now().format(FILE_TIMESTAMP);
            Path outputFile = outputDirectory.resolve("benchmark-" + timestamp + ".csv");

            try (BufferedWriter writer = Files.newBufferedWriter(
                    outputFile,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE
            )) {
                writeMetric(writer, "mod_version", "1.2.0-dev");
                writeMetric(writer, "os_name", environment.operatingSystem());
                writeMetric(writer, "os_version", environment.operatingSystemVersion());
                writeMetric(writer, "architecture", environment.architecture());
                writeMetric(writer, "java_version", environment.javaVersion());
                writeMetric(writer, "java_vendor", environment.javaVendor());
                writeMetric(writer, "available_processors", Integer.toString(environment.availableProcessors()));
                writeMetric(writer, "max_heap_bytes", Long.toString(environment.maxHeapBytes()));
                writeMetric(writer, "framebuffer_width", Integer.toString(environment.framebufferWidth()));
                writeMetric(writer, "framebuffer_height", Integer.toString(environment.framebufferHeight()));
                writeMetric(writer, "dimension", environment.dimension());
                writeMetric(writer, "player_block_x", Integer.toString(environment.playerBlockX()));
                writeMetric(writer, "player_block_y", Integer.toString(environment.playerBlockY()));
                writeMetric(writer, "player_block_z", Integer.toString(environment.playerBlockZ()));
                writeMetric(writer, "minecraft_version", "1.21.11");
                writeMetric(writer, "warmup_seconds", Integer.toString(WARMUP_SECONDS));
                writeMetric(writer, "measurement_seconds", Integer.toString(MEASUREMENT_SECONDS));
                writeMetric(writer, "captured_frames", Integer.toString(summary.sampleCount()));
                writeMetric(writer, "dropped_frames_after_capacity", Integer.toString(overflowCount));
                writeMetric(writer, "average_fps", format(summary.averageFps()));
                writeMetric(writer, "one_percent_low_fps", format(summary.onePercentLowFps()));
                writeMetric(writer, "average_frametime_ms", format(summary.averageFrameTimeMs()));
                writeMetric(writer, "p95_frametime_ms", format(summary.p95FrameTimeMs()));
                writeMetric(writer, "p99_frametime_ms", format(summary.p99FrameTimeMs()));
                writeMetric(writer, "maximum_frametime_ms", format(summary.maximumFrameTimeMs()));
                writeMetric(writer, "heap_used_mib_at_end", format(memory.heapUsedMiB()));
                writeMetric(writer, "heap_max_mib", format(memory.heapMaxMiB()));
                writeMetric(writer, "process_cpu_load_at_end", format(memory.processCpuLoad()));
                writeMetric(writer, "system_cpu_load_at_end", format(memory.systemCpuLoad()));
                writeMetric(writer, "gc_collections_at_end", Long.toString(memory.gcCollectionCount()));
                writeMetric(writer, "gc_time_ms_at_end", Long.toString(memory.gcCollectionTimeMs()));
                writeMetric(writer, "client_tick_average_ms_at_end",
                        format(diagnostics.clientTickMetrics().averageMs()));
                writeMetric(writer, "integrated_server_tick_average_ms_at_end",
                        format(diagnostics.serverTickMetrics().averageMs()));
                writeMetric(writer, "world_render_profiling_enabled",
                        Boolean.toString(telemetry.worldRender().enabled()));
                writeMetric(writer, "world_render_recorded_frames",
                        Integer.toString(telemetry.worldRender().recordedFrames()));
                for (var metric : telemetry.worldRenderPhases()) {
                    String prefix = "world_render_" + metric.phase().name().toLowerCase(Locale.ROOT);
                    writeMetric(writer, prefix + "_active_frames", Integer.toString(metric.activeFrames()));
                    writeMetric(writer, prefix + "_calls", Long.toString(metric.calls()));
                    writeMetric(writer, prefix + "_average_active_ms", format(metric.averageActiveMs()));
                    writeMetric(writer, prefix + "_p95_ms", format(metric.p95Ms()));
                    writeMetric(writer, prefix + "_maximum_ms", format(metric.maximumMs()));
                }

                writeMetric(writer, "chunk_telemetry_enabled",
                        Boolean.toString(telemetry.chunkPipeline().enabled()));
                for (var metric : telemetry.chunkPhases()) {
                    String prefix = "chunk_" + metric.phase().name().toLowerCase(Locale.ROOT);
                    writeMetric(writer, prefix + "_calls", Long.toString(metric.calls()));
                    writeMetric(writer, prefix + "_average_ms", format(metric.averageMs()));
                    writeMetric(writer, prefix + "_maximum_ms", format(metric.maximumMs()));
                }

                writeMetric(writer, "visibility_telemetry_enabled",
                        Boolean.toString(telemetry.visibility().enabled()));
                var visibility = telemetry.visibilityMetrics();
                writeMetric(writer, "visibility_sample_frames", Integer.toString(visibility.sampleCount()));
                writeMetric(writer, "visibility_total_queries", Long.toString(visibility.totalQueries()));
                writeMetric(writer, "visibility_total_visible", Long.toString(visibility.totalVisible()));
                writeMetric(writer, "visibility_total_culled", Long.toString(visibility.totalCulled()));
                writeMetric(writer, "visibility_culling_rate_percent", format(visibility.cullingRatePercent()));

                var frustumCache = telemetry.frustumCache();
                writeMetric(writer, "frustum_cache_enabled", Boolean.toString(frustumCache.enabled()));
                writeMetric(writer, "frustum_cache_hits", Long.toString(frustumCache.hits()));
                writeMetric(writer, "frustum_cache_misses", Long.toString(frustumCache.misses()));
                writeMetric(writer, "frustum_cache_hit_rate_percent", format(frustumCache.hitRatePercent()));
                writeMetric(writer, "frustum_cache_collisions", Long.toString(frustumCache.collisions()));
                writeMetric(writer, "frustum_cache_invalidations", Long.toString(frustumCache.invalidations()));

                var queue = telemetry.chunkQueue();
                writeMetric(writer, "chunk_queue_available", Boolean.toString(queue.available()));
                writeMetric(writer, "chunk_tasks_scheduled_at_end", Integer.toString(queue.scheduledTasks()));
                writeMetric(writer, "chunk_uploads_waiting_at_end", Integer.toString(queue.chunksWaitingForUpload()));
                writeMetric(writer, "chunk_free_buffers_at_end", Integer.toString(queue.freeBufferCount()));

                var adaptive = telemetry.adaptive();
                writeMetric(writer, "adaptive_dispatch_enabled", Boolean.toString(adaptive.enabled()));
                writeMetric(writer, "adaptive_dispatch_workers_target", Integer.toString(adaptive.targetConcurrentTasks()));
                writeMetric(writer, "adaptive_dispatch_workers_maximum", Integer.toString(adaptive.maximumWorkers()));
                writeMetric(writer, "adaptive_dispatches_deferred", Long.toString(adaptive.deferredDispatches()));
                writeMetric(writer, "adaptive_upload_pressure_at_end", Boolean.toString(adaptive.uploadPressure()));

                writer.newLine();
                writer.write("frame_index,frametime_ns,frametime_ms");
                writer.newLine();

                for (int i = 0; i < samples.length; i++) {
                    writer.write(Integer.toString(i));
                    writer.write(',');
                    writer.write(Long.toString(samples[i]));
                    writer.write(',');
                    writer.write(format(samples[i] / 1_000_000.0));
                    writer.newLine();
                }
            }

            outputPath = outputFile.toAbsolutePath().toString();
            state = BenchmarkStatus.State.SAVED;
            ProjectFpsLegacyClient.LOGGER.info(
                    "Benchmark CSV salvo em {} ({} quadros, {} descartados por limite de capacidade).",
                    outputPath,
                    samples.length,
                    overflowCount
            );
        } catch (Exception exception) {
            error = exception.getClass().getSimpleName() + ": " + String.valueOf(exception.getMessage());
            state = BenchmarkStatus.State.FAILED;
            ProjectFpsLegacyClient.LOGGER.error("Falha ao salvar o benchmark do Project FPS Legacy.", exception);
        }
    }

    private static void writeMetric(BufferedWriter writer, String name, String value) throws IOException {
        writeCsvField(writer, name);
        writer.write(',');
        writeCsvField(writer, value);
        writer.newLine();
    }

    private static void writeCsvField(BufferedWriter writer, String value) throws IOException {
        String safe = value == null ? "" : value;
        if (safe.indexOf(',') >= 0 || safe.indexOf('"') >= 0
                || safe.indexOf('\n') >= 0 || safe.indexOf('\r') >= 0) {
            writer.write('"');
            writer.write(safe.replace("\"", "\"\""));
            writer.write('"');
        } else {
            writer.write(safe);
        }
    }

    private static String format(double value) {
        return Double.isFinite(value) && value >= 0.0
                ? String.format(Locale.ROOT, "%.4f", value)
                : "N/D";
    }

    public BenchmarkStatus snapshot() {
        long now = System.nanoTime();
        int remaining = secondsRemaining;

        if (state == BenchmarkStatus.State.WARMUP) {
            remaining = (int) Math.max(0L,
                    (warmupEndNanos - now + SECOND_NANOS - 1L) / SECOND_NANOS);
        } else if (state == BenchmarkStatus.State.RECORDING) {
            remaining = (int) Math.max(0L,
                    (measurementEndNanos - now + SECOND_NANOS - 1L) / SECOND_NANOS);
        }

        return new BenchmarkStatus(
                state,
                capturedFrames,
                droppedFrames,
                remaining,
                outputPath,
                error
        );
    }

    public void shutdown() {
        writerExecutor.shutdown();
    }
}
