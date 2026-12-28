package com.iansantos.projectfpslegacy.scheduler;

/** Immutable scheduler telemetry snapshot. */
public record SchedulerSnapshot(
        int configuredWorkers,
        int poolThreads,
        int activeTasks,
        int queuedTasks,
        int queueCapacity,
        long submittedTasks,
        long startedTasks,
        long completedTasks,
        long failedTasks,
        long rejectedTasks,
        long cancelledTasks,
        double averageExecutionTimeMs,
        boolean closed
) {
}
