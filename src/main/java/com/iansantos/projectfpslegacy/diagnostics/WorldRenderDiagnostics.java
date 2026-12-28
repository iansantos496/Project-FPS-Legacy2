package com.iansantos.projectfpslegacy.diagnostics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Opt-in, client-render-thread timings for the 1.21.11 world-render pipeline.
 *
 * <p>Measurements are wall-clock CPU-side durations around methods/events. They
 * are not GPU timer queries and must not be interpreted as GPU execution time.
 * All samples are bounded to a rolling window of 1,200 client frames.</p>
 */
public final class WorldRenderDiagnostics {
    public static final WorldRenderDiagnostics INSTANCE = new WorldRenderDiagnostics();

    private static final int CAPACITY = 1_200;
    private final long[][] durationSamples = new long[Phase.values().length][CAPACITY];
    private final int[][] callSamples = new int[Phase.values().length][CAPACITY];

    private final ThreadLocal<FrameCounters> frameCounters =
            ThreadLocal.withInitial(FrameCounters::new);

    private int nextIndex;
    private int size;
    private volatile boolean enabled;

    private WorldRenderDiagnostics() {
    }

    public enum Phase {
        WORLD_RENDER_TOTAL("WorldRenderer.render"),
        WORLD_EXTRACTION("Extração do mundo"),
        ENTITY_STATE_EXTRACTION("Preparação de estados de entidades"),
        BLOCK_ENTITY_STATE_EXTRACTION("Preparação de estados de blocos com entidade"),
        ENTITY_COMMAND_SUBMISSION("Preparação de comandos de entidades"),
        BLOCK_ENTITY_COMMAND_SUBMISSION("Preparação de comandos de blocos com entidade"),
        ENTITY_AND_BLOCK_ENTITY_DRAW_PASS("Passe de desenho: entidades + blocos com entidade"),
        MAIN_WORLD_DRAW_PASS("Passe principal do mundo");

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
        FrameCounters counters = frameCounters.get();
        counters.clear();
        resetWindow();
    }

    /** Called at the start of each client render cycle. */
    public void beginFrame() {
        FrameCounters counters = frameCounters.get();
        counters.clear();
        counters.active = enabled;
    }

    /** Called at the end of each client render cycle. */
    public void endFrame() {
        FrameCounters counters = frameCounters.get();
        if (!counters.active) {
            return;
        }

        for (Phase phase : Phase.values()) {
            int phaseIndex = phase.ordinal();
            durationSamples[phaseIndex][nextIndex] = counters.durationsNanos[phaseIndex];
            callSamples[phaseIndex][nextIndex] = counters.calls[phaseIndex];
        }

        nextIndex = (nextIndex + 1) % CAPACITY;
        if (size < CAPACITY) {
            size++;
        }
        counters.clear();
    }

    /**
     * Starts timing an instrumented method. Returns zero when profiling is
     * disabled or the current frame is not active.
     */
    public long startMethod() {
        FrameCounters counters = frameCounters.get();
        return enabled && counters.active ? System.nanoTime() : 0L;
    }

    /** Records the duration of one instrumented method invocation. */
    public void endMethod(Phase phase, long startNanos) {
        if (startNanos <= 0L) {
            return;
        }

        FrameCounters counters = frameCounters.get();
        if (!counters.active) {
            return;
        }

        addDuration(counters, phase, Math.max(0L, System.nanoTime() - startNanos));
    }

    /** Starts a phase measured by paired Fabric rendering events. */
    public void beginInterval(Phase phase) {
        FrameCounters counters = frameCounters.get();
        if (!enabled || !counters.active) {
            return;
        }
        counters.intervalStarts[phase.ordinal()] = System.nanoTime();
    }

    /** Ends a phase measured by paired Fabric rendering events. */
    public void endInterval(Phase phase) {
        FrameCounters counters = frameCounters.get();
        if (!counters.active) {
            return;
        }

        int index = phase.ordinal();
        long startNanos = counters.intervalStarts[index];
        counters.intervalStarts[index] = 0L;
        if (startNanos > 0L) {
            addDuration(counters, phase, Math.max(0L, System.nanoTime() - startNanos));
        }
    }

    public void reset() {
        resetWindow();
        frameCounters.get().clear();
    }

    public Snapshot snapshot() {
        List<PhaseMetrics> metrics = new ArrayList<>(Phase.values().length);

        for (Phase phase : Phase.values()) {
            int phaseIndex = phase.ordinal();
            long[] activeDurations = new long[size];
            int activeFrameCount = 0;
            long totalNanos = 0L;
            long totalCalls = 0L;
            long maximumNanos = 0L;

            int start = (nextIndex - size + CAPACITY) % CAPACITY;
            for (int i = 0; i < size; i++) {
                int sampleIndex = (start + i) % CAPACITY;
                long duration = durationSamples[phaseIndex][sampleIndex];
                int calls = callSamples[phaseIndex][sampleIndex];
                totalCalls += calls;

                if (duration > 0L) {
                    activeDurations[activeFrameCount++] = duration;
                    totalNanos += duration;
                    maximumNanos = Math.max(maximumNanos, duration);
                }
            }

            if (activeFrameCount == 0) {
                metrics.add(PhaseMetrics.empty(phase));
                continue;
            }

            long[] sorted = Arrays.copyOf(activeDurations, activeFrameCount);
            Arrays.sort(sorted);
            int p95Index = Math.max(0, Math.min(
                    activeFrameCount - 1,
                    (int) Math.ceil(activeFrameCount * 0.95) - 1
            ));

            metrics.add(new PhaseMetrics(
                    phase,
                    activeFrameCount,
                    totalCalls,
                    totalNanos / (double) activeFrameCount / 1_000_000.0,
                    sorted[p95Index] / 1_000_000.0,
                    maximumNanos / 1_000_000.0
            ));
        }

        return new Snapshot(enabled, size, List.copyOf(metrics));
    }

    private static void addDuration(FrameCounters counters, Phase phase, long durationNanos) {
        int index = phase.ordinal();
        counters.durationsNanos[index] += durationNanos;
        counters.calls[index]++;
    }

    private void resetWindow() {
        for (long[] samples : durationSamples) {
            Arrays.fill(samples, 0L);
        }
        for (int[] samples : callSamples) {
            Arrays.fill(samples, 0);
        }
        nextIndex = 0;
        size = 0;
    }

    private static final class FrameCounters {
        private final long[] durationsNanos = new long[Phase.values().length];
        private final int[] calls = new int[Phase.values().length];
        private final long[] intervalStarts = new long[Phase.values().length];
        private boolean active;

        private void clear() {
            Arrays.fill(durationsNanos, 0L);
            Arrays.fill(calls, 0);
            Arrays.fill(intervalStarts, 0L);
            active = false;
        }
    }

    public record PhaseMetrics(
            Phase phase,
            int activeFrames,
            long calls,
            double averageActiveMs,
            double p95Ms,
            double maximumMs
    ) {
        private static PhaseMetrics empty(Phase phase) {
            return new PhaseMetrics(phase, 0, 0L, 0.0, 0.0, 0.0);
        }
    }

    public record Snapshot(boolean enabled, int recordedFrames, List<PhaseMetrics> phases) {
        public PhaseMetrics get(Phase phase) {
            return phases.get(phase.ordinal());
        }
    }
}
