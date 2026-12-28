package com.iansantos.projectfpslegacy.diagnostics;

import com.iansantos.projectfpslegacy.mixin.ChunkBuilderExecutorAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.chunk.ChunkBuilder;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Low-overhead telemetry for Minecraft's native chunk-render pipeline.
 *
 * <p>Timings are wall-clock durations around CPU-side Java methods. They are
 * not GPU timer queries. Some phases run on worker threads; counters are
 * concurrency-safe and aggregate calls across all threads.</p>
 */
public final class ChunkPipelineDiagnostics {
    public static final ChunkPipelineDiagnostics INSTANCE = new ChunkPipelineDiagnostics();

    private final EnumMap<Phase, Counters> counters = new EnumMap<>(Phase.class);
    private final ThreadLocal<long[]> starts =
            ThreadLocal.withInitial(() -> new long[Phase.values().length]);

    private final AdaptiveChunkDispatchController adaptiveController =
            new AdaptiveChunkDispatchController();

    private volatile boolean enabled = true;
    private volatile ExecutorService adaptiveExecutor;
    private volatile ExecutorSnapshot latestExecutorSnapshot = ExecutorSnapshot.unavailable();

    public ChunkPipelineDiagnostics() {
        for (Phase phase : Phase.values()) {
            counters.put(phase, new Counters());
        }
    }

    public enum Phase {
        REBUILD_DISPATCH("Pedido de rebuild de section"),
        TASK_SEND("Envio de tarefa"),
        TASK_SCHEDULING("Agendamento interno de tarefas"),
        TASK_QUEUE_ENQUEUE("Entrada na fila de tarefas"),
        TASK_QUEUE_DEQUEUE("Retirada da fila por proximidade"),
        CHUNK_MESH_BUILD("Construção CPU do mesh de chunk"),
        TRANSLUCENT_SORT("Ordenação de geometria translúcida"),
        CHUNK_UPLOAD_STAGE("Processamento da fila de upload");

        private final String displayName;

        Phase(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * Refreshes executor statistics from the client tick thread.
     * The retained ExecutorService exposes thread-safe counters and lets the
     * dequeue hook read current worker/queue pressure without touching Minecraft
     * world or renderer objects from that hook.
     */
    public void updateAdaptiveController(MinecraftClient client) {
        if (client == null || client.worldRenderer == null) {
            adaptiveExecutor = null;
            latestExecutorSnapshot = ExecutorSnapshot.unavailable();
            adaptiveController.update(
                    FrameTimeRecorder.INSTANCE.getSmoothedFrameTimeNanos(),
                    latestExecutorSnapshot,
                    -1,
                    -1,
                    -1
            );
            return;
        }

        WorldRenderer renderer = client.worldRenderer;
        ChunkBuilder builder = renderer.getChunkBuilder();
        if (builder == null) {
            adaptiveExecutor = null;
            latestExecutorSnapshot = ExecutorSnapshot.unavailable();
            adaptiveController.update(
                    FrameTimeRecorder.INSTANCE.getSmoothedFrameTimeNanos(),
                    latestExecutorSnapshot,
                    -1,
                    -1,
                    -1
            );
            return;
        }

        ExecutorService service = ((ChunkBuilderExecutorAccessor) (Object) builder)
                .projectfpslegacy$getExecutor()
                .service();

        adaptiveExecutor = service;
        latestExecutorSnapshot = ExecutorSnapshot.capture(service);
        adaptiveController.update(
                FrameTimeRecorder.INSTANCE.getSmoothedFrameTimeNanos(),
                latestExecutorSnapshot,
                builder.getScheduledTaskCount(),
                builder.getChunksToUpload(),
                builder.getFreeBufferCount()
        );
    }

    /**
     * Called immediately before vanilla removes the nearest task from its queue.
     * Only thread-safe ExecutorService counters are queried here.
     */
    public boolean shouldDeferTaskDispatch() {
        if (!adaptiveController.isEnabled()) {
            return false;
        }

        ExecutorService service = adaptiveExecutor;
        if (service == null) {
            return false;
        }

        int activeWorkers;
        int queuedTasks;
        int maximumWorkers;

        if (service instanceof ThreadPoolExecutor pool) {
            activeWorkers = pool.getActiveCount();
            queuedTasks = pool.getQueue().size();
            maximumWorkers = pool.getMaximumPoolSize();
        } else if (service instanceof ForkJoinPool pool) {
            activeWorkers = pool.getActiveThreadCount();
            long queued = pool.getQueuedTaskCount();
            queuedTasks = queued > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) queued;
            maximumWorkers = pool.getParallelism();
        } else {
            return false;
        }

        if (adaptiveController.shouldDefer(activeWorkers, queuedTasks, maximumWorkers)) {
            adaptiveController.recordDeferredDispatch();
            return true;
        }
        return false;
    }

    public void setAdaptiveDispatchEnabled(boolean enabled) {
        adaptiveController.setEnabled(enabled);
    }

    public AdaptiveChunkDispatchController.Snapshot adaptiveSnapshot() {
        return adaptiveController.snapshot(latestExecutorSnapshot);
    }

    /** Begin timing on the current thread. Pair with {@link #end(Phase)}. */
    public void begin(Phase phase) {
        long[] threadStarts = starts.get();
        threadStarts[phase.ordinal()] = enabled ? System.nanoTime() : 0L;
    }

    /** End timing on the same thread that called {@link #begin(Phase)}. */
    public void end(Phase phase) {
        long[] threadStarts = starts.get();
        int index = phase.ordinal();
        long startNanos = threadStarts[index];
        threadStarts[index] = 0L;

        if (startNanos <= 0L || !enabled) {
            return;
        }

        long elapsed = Math.max(0L, System.nanoTime() - startNanos);
        counters.get(phase).record(elapsed);
    }

    public void reset() {
        for (Counters counter : counters.values()) {
            counter.reset();
        }
        java.util.Arrays.fill(starts.get(), 0L);
        adaptiveController.resetDeferredDispatchCount();
    }

    public Snapshot snapshot() {
        List<PhaseMetrics> phaseMetrics = new ArrayList<>(Phase.values().length);
        for (Phase phase : Phase.values()) {
            phaseMetrics.add(counters.get(phase).snapshot(phase));
        }
        return new Snapshot(enabled, List.copyOf(phaseMetrics));
    }

    /**
     * Reads vanilla's queue, buffer and worker-executor counters.
     * Must be called from the client thread.
     */
    public QueueSnapshot queueSnapshot() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.worldRenderer == null) {
            return QueueSnapshot.unavailable();
        }

        WorldRenderer renderer = client.worldRenderer;
        ChunkBuilder builder = renderer.getChunkBuilder();
        if (builder == null) {
            return QueueSnapshot.unavailable();
        }

        var executor = ((ChunkBuilderExecutorAccessor) (Object) builder)
                .projectfpslegacy$getExecutor();

        return new QueueSnapshot(
                true,
                builder.getScheduledTaskCount(),
                builder.getChunksToUpload(),
                builder.getFreeBufferCount(),
                renderer.getChunkCount(),
                renderer.getCompletedChunkCount(),
                ExecutorSnapshot.capture(executor.service())
        );
    }

    private static final class Counters {
        private final LongAdder calls = new LongAdder();
        private final LongAdder totalNanos = new LongAdder();
        private final AtomicLong maximumNanos = new AtomicLong();

        private void record(long durationNanos) {
            calls.increment();
            totalNanos.add(durationNanos);
            maximumNanos.accumulateAndGet(durationNanos, Math::max);
        }

        private PhaseMetrics snapshot(Phase phase) {
            long count = calls.sum();
            long total = totalNanos.sum();
            long maximum = maximumNanos.get();

            return new PhaseMetrics(
                    phase,
                    count,
                    count == 0L ? 0.0 : total / (double) count / 1_000_000.0,
                    maximum / 1_000_000.0
            );
        }

        private void reset() {
            calls.reset();
            totalNanos.reset();
            maximumNanos.set(0L);
        }
    }

    public record PhaseMetrics(
            Phase phase,
            long calls,
            double averageMs,
            double maximumMs
    ) {
    }

    public record Snapshot(boolean enabled, List<PhaseMetrics> phases) {
        public PhaseMetrics get(Phase phase) {
            return phases.get(phase.ordinal());
        }
    }

    public record QueueSnapshot(
            boolean available,
            int scheduledTasks,
            int chunksWaitingForUpload,
            int freeBufferCount,
            double builtChunkCount,
            int completedChunkCount,
            ExecutorSnapshot executor
    ) {
        private static QueueSnapshot unavailable() {
            return new QueueSnapshot(false, 0, 0, 0, 0, 0, ExecutorSnapshot.unavailable());
        }
    }
}
