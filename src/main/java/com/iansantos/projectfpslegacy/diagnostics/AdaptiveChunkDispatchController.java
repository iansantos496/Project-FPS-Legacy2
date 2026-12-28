package com.iansantos.projectfpslegacy.diagnostics;

/**
 * Conservative back-pressure controller for vanilla chunk task dispatch.
 *
 * <p>The controller never removes, cancels, or reorders tasks. It only asks
 * the vanilla queue not to dequeue another task while the worker pool is at
 * its current budget, or while completed chunk meshes are backing up waiting
 * for upload with almost no free build buffers.</p>
 *
 * <p>Frame-time and upload-pressure thresholds use hysteresis. A single slow
 * frame or short-lived upload spike cannot change the policy. This is
 * admission control, not a replacement executor and not a guarantee of
 * higher FPS.</p>
 */
public final class AdaptiveChunkDispatchController {
    private static final long SLOW_FRAME_NANOS = 85_000_000L;
    private static final long SEVERE_FRAME_NANOS = 130_000_000L;
    private static final long RECOVERY_FRAME_NANOS = 60_000_000L;

    private static final int SLOW_TICKS_TO_LIMIT = 8;
    private static final int SEVERE_TICKS_TO_LIMIT = 4;
    private static final int RECOVERY_TICKS_TO_RESTORE = 30;
    private static final int UPLOAD_PRESSURE_TICKS_TO_ACTIVATE = 4;
    private static final int UPLOAD_PRESSURE_TICKS_TO_CLEAR = 4;

    private final java.util.concurrent.atomic.LongAdder deferredDispatches =
            new java.util.concurrent.atomic.LongAdder();

    private volatile boolean enabled = false;
    private volatile int targetConcurrentTasks = -1;
    private volatile int maximumWorkers = -1;
    private volatile long smoothedFrameTimeNanos;

    private volatile int pendingChunkTasks = -1;
    private volatile int pendingUploads = -1;
    private volatile int freeBuffers = -1;
    private volatile boolean uploadPressureActive;

    // Updated only from the client tick thread.
    private int slowTicks;
    private int severeTicks;
    private int recoveryTicks;
    private int uploadPressureTicks;
    private int uploadRecoveryTicks;

    public synchronized void update(
            long frameTimeNanos,
            ExecutorSnapshot executor,
            int pendingChunkTasks,
            int pendingUploads,
            int freeBuffers
    ) {
        smoothedFrameTimeNanos = Math.max(0L, frameTimeNanos);
        this.pendingChunkTasks = pendingChunkTasks;
        this.pendingUploads = pendingUploads;
        this.freeBuffers = freeBuffers;

        if (executor == null || !executor.available()
                || executor.maximumWorkers() < 2
                || executor.activeWorkers() < 0) {
            maximumWorkers = executor == null ? -1 : executor.maximumWorkers();
            targetConcurrentTasks = maximumWorkers;
            resetStreaks();
            uploadPressureActive = false;
            return;
        }

        int availableWorkers = executor.maximumWorkers();
        if (maximumWorkers != availableWorkers) {
            maximumWorkers = availableWorkers;
            targetConcurrentTasks = availableWorkers;
            resetStreaks();
            uploadPressureActive = false;
        }

        if (!enabled) {
            targetConcurrentTasks = availableWorkers;
            resetStreaks();
            uploadPressureActive = false;
            return;
        }

        updateUploadPressure(availableWorkers, pendingUploads, freeBuffers);

        if (frameTimeNanos <= 0L) {
            return;
        }

        severeTicks = frameTimeNanos >= SEVERE_FRAME_NANOS ? severeTicks + 1 : 0;
        slowTicks = frameTimeNanos >= SLOW_FRAME_NANOS ? slowTicks + 1 : 0;
        recoveryTicks = frameTimeNanos <= RECOVERY_FRAME_NANOS ? recoveryTicks + 1 : 0;

        if (severeTicks >= SEVERE_TICKS_TO_LIMIT) {
            targetConcurrentTasks = Math.max(1, availableWorkers - 2);
        } else if (slowTicks >= SLOW_TICKS_TO_LIMIT) {
            targetConcurrentTasks = Math.min(
                    targetConcurrentTasks,
                    Math.max(1, availableWorkers - 1)
            );
        } else if (recoveryTicks >= RECOVERY_TICKS_TO_RESTORE && !uploadPressureActive) {
            targetConcurrentTasks = availableWorkers;
            resetFrameStreaks();
        }
    }

    private void updateUploadPressure(int workers, int pendingUploads, int freeBuffers) {
        if (pendingUploads < 0 || freeBuffers < 0) {
            uploadPressureTicks = 0;
            uploadRecoveryTicks = 0;
            uploadPressureActive = false;
            return;
        }

        int triggerThreshold = Math.max(6, workers * 2);
        int clearThreshold = Math.max(2, triggerThreshold / 2);

        if (!uploadPressureActive) {
            boolean overloaded = pendingUploads >= triggerThreshold && freeBuffers <= 1;
            uploadPressureTicks = overloaded ? uploadPressureTicks + 1 : 0;
            if (uploadPressureTicks >= UPLOAD_PRESSURE_TICKS_TO_ACTIVATE) {
                uploadPressureActive = true;
                uploadRecoveryTicks = 0;
            }
        } else {
            boolean recovered = pendingUploads < clearThreshold || freeBuffers >= 3;
            uploadRecoveryTicks = recovered ? uploadRecoveryTicks + 1 : 0;
            if (uploadRecoveryTicks >= UPLOAD_PRESSURE_TICKS_TO_CLEAR) {
                uploadPressureActive = false;
                uploadPressureTicks = 0;
                uploadRecoveryTicks = 0;
            }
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
        uploadPressureActive = false;
        resetStreaks();
    }

    /**
     * Returns whether another task should remain in vanilla's pending queue.
     * Counts both running and waiting executor work so a fast dispatch loop
     * cannot overfill the pool before its active-thread counter catches up.
     */
    public boolean shouldDefer(int activeWorkers, int queuedExecutorTasks, int currentMaximumWorkers) {
        int target = targetConcurrentTasks;
        if (!enabled || target < 1 || currentMaximumWorkers < 2 || activeWorkers < 0) {
            return false;
        }

        if (uploadPressureActive) {
            return true;
        }

        long workersInUse = (long) activeWorkers + Math.max(0, queuedExecutorTasks);
        return workersInUse >= target && target < currentMaximumWorkers;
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
                deferredDispatches.sum(),
                pendingChunkTasks,
                pendingUploads,
                freeBuffers,
                uploadPressureActive
        );
    }

    private void resetFrameStreaks() {
        slowTicks = 0;
        severeTicks = 0;
        recoveryTicks = 0;
    }

    private void resetStreaks() {
        resetFrameStreaks();
        uploadPressureTicks = 0;
        uploadRecoveryTicks = 0;
    }

    public record Snapshot(
            boolean enabled,
            int maximumWorkers,
            int targetConcurrentTasks,
            int activeWorkers,
            int queuedExecutorTasks,
            long smoothedFrameTimeNanos,
            long deferredDispatches,
            int pendingChunkTasks,
            int pendingUploads,
            int freeBuffers,
            boolean uploadPressure
    ) {
        public boolean available() {
            return maximumWorkers > 1 && targetConcurrentTasks > 0;
        }

        public boolean holdingTasks() {
            if (!enabled || !available()) {
                return false;
            }
            if (uploadPressure) {
                return true;
            }
            return activeWorkers >= 0
                    && (long) activeWorkers + Math.max(0, queuedExecutorTasks) >= targetConcurrentTasks
                    && targetConcurrentTasks < maximumWorkers;
        }

        public double smoothedFrameTimeMs() {
            return smoothedFrameTimeNanos / 1_000_000.0;
        }
    }
}
