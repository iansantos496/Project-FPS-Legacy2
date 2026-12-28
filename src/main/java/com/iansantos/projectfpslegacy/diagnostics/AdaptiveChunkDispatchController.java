package com.iansantos.projectfpslegacy.diagnostics;

import java.util.concurrent.atomic.LongAdder;

/**
 * Conservative back-pressure controller for vanilla chunk task dispatch.
 *
 * <p>The controller never removes, cancels, or reorders tasks. It only asks
 * the vanilla queue not to dequeue another task while its existing worker
 * pool is at the current concurrency budget. Vanilla retains the queued task
 * and its own scheduler remains responsible for retrying after work completes.</p>
 *
 * <p>Frame-time thresholds use an exponential moving average and hysteresis
 * so a single slow frame cannot change the policy. This is admission control,
 * not a replacement executor and not a guarantee of higher FPS.</p>
 */
public final class AdaptiveChunkDispatchController {
    private static final long SLOW_FRAME_NANOS = 85_000_000L;
    private static final long SEVERE_FRAME_NANOS = 130_000_000L;
    private static final long RECOVERY_FRAME_NANOS = 60_000_000L;

    private static final int SLOW_TICKS_TO_LIMIT = 8;
    private static final int SEVERE_TICKS_TO_LIMIT = 4;
    private static final int RECOVERY_TICKS_TO_RESTORE = 30;

    private final LongAdder deferredDispatches = new LongAdder();

    private volatile boolean enabled = true;
    private volatile int targetConcurrentTasks = -1;
    private volatile int maximumWorkers = -1;
    private volatile long smoothedFrameTimeNanos;

    // Updated only from the client tick thread.
    private int slowTicks;
    private int severeTicks;
    private int recoveryTicks;

    public synchronized void update(long frameTimeNanos, ExecutorSnapshot executor) {
        smoothedFrameTimeNanos = Math.max(0L, frameTimeNanos);

        if (executor == null || !executor.available()
                || executor.maximumWorkers() < 2
                || executor.activeWorkers() < 0) {
            maximumWorkers = executor == null ? -1 : executor.maximumWorkers();
            targetConcurrentTasks = maximumWorkers;
            resetStreaks();
            return;
        }

        int availableWorkers = executor.maximumWorkers();
        if (maximumWorkers != availableWorkers) {
            maximumWorkers = availableWorkers;
            targetConcurrentTasks = availableWorkers;
            resetStreaks();
        }

        if (!enabled) {
            targetConcurrentTasks = availableWorkers;
            resetStreaks();
            return;
        }

        if (frameTimeNanos <= 0L) {
            return;
        }

        severeTicks = frameTimeNanos >= SEVERE_FRAME_NANOS ? severeTicks + 1 : 0;
        slowTicks = frameTimeNanos >= SLOW_FRAME_NANOS ? slowTicks + 1 : 0;
        recoveryTicks = frameTimeNanos <= RECOVERY_FRAME_NANOS ? recoveryTicks + 1 : 0;

        // Tighten the budget only after sustained pressure. The severe profile
        // leaves at least one vanilla worker available for chunk work.
        if (severeTicks >= SEVERE_TICKS_TO_LIMIT) {
            targetConcurrentTasks = Math.max(1, availableWorkers - 2);
        } else if (slowTicks >= SLOW_TICKS_TO_LIMIT) {
            targetConcurrentTasks = Math.min(
                    targetConcurrentTasks,
                    Math.max(1, availableWorkers - 1)
            );
        } else if (recoveryTicks >= RECOVERY_TICKS_TO_RESTORE) {
            targetConcurrentTasks = availableWorkers;
            resetStreaks();
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public synchronized void setEnabled(boolean enabled) {
        if (this.enabled == enabled) {
            return;
        }

        this.enabled = enabled;
        targetConcurrentTasks = maximumWorkers;
        resetStreaks();
    }

    /**
     * Returns whether another task should remain in vanilla's pending queue.
     * Counts both running and waiting work so a fast dispatch loop cannot
     * overfill the executor before its active-thread counter catches up.
     */
    public boolean shouldDefer(int activeWorkers, int queuedExecutorTasks, int currentMaximumWorkers) {
        int target = targetConcurrentTasks;
        if (!enabled || target < 1 || currentMaximumWorkers <= target || activeWorkers < 0) {
            return false;
        }

        long workersInUse = (long) activeWorkers + Math.max(0, queuedExecutorTasks);
        return workersInUse >= target;
    }

    public void recordDeferredDispatch() {
        deferredDispatches.increment();
    }

    public void resetDeferredDispatchCount() {
        deferredDispatches.reset();
    }

    public Snapshot snapshot(ExecutorSnapshot executor) {
        int active = executor == null ? -1 : executor.activeWorkers();
        int queued = executor == null ? -1 : executor.queuedTasks();
        int maximum = executor == null ? -1 : executor.maximumWorkers();

        return new Snapshot(
                enabled,
                maximumWorkers,
                targetConcurrentTasks,
                active,
                queued,
                smoothedFrameTimeNanos,
                deferredDispatches.sum()
        );
    }

    private void resetStreaks() {
        slowTicks = 0;
        severeTicks = 0;
        recoveryTicks = 0;
    }

    public record Snapshot(
            boolean enabled,
            int maximumWorkers,
            int targetConcurrentTasks,
            int activeWorkers,
            int queuedExecutorTasks,
            long smoothedFrameTimeNanos,
            long deferredDispatches
    ) {
        public boolean available() {
            return maximumWorkers > 1 && targetConcurrentTasks > 0;
        }

        public boolean holdingTasks() {
            return enabled
                    && available()
                    && activeWorkers >= 0
                    && (long) activeWorkers + Math.max(0, queuedExecutorTasks) >= targetConcurrentTasks
                    && targetConcurrentTasks < maximumWorkers;
        }

        public double smoothedFrameTimeMs() {
            return smoothedFrameTimeNanos / 1_000_000.0;
        }
    }
}
