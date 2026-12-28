package com.iansantos.projectfpslegacy.diagnostics;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Best-effort snapshot of the ExecutorService used by vanilla's ChunkBuilder.
 *
 * <p>Only reads public executor statistics. Unknown executor implementations
 * are reported as available but with -1 for metrics that cannot be queried.
 * No executor configuration or scheduling behavior is modified.</p>
 */
public record ExecutorSnapshot(
        boolean available,
        String executorType,
        int currentWorkers,
        int activeWorkers,
        int maximumWorkers,
        int queuedTasks,
        long completedTasks,
        long stealCount
) {
    public static ExecutorSnapshot capture(ExecutorService service) {
        if (service == null) {
            return unavailable();
        }

        String type = service.getClass().getSimpleName();
        if (service instanceof ThreadPoolExecutor pool) {
            return new ExecutorSnapshot(
                    true,
                    type,
                    pool.getPoolSize(),
                    pool.getActiveCount(),
                    pool.getMaximumPoolSize(),
                    pool.getQueue().size(),
                    pool.getCompletedTaskCount(),
                    -1L
            );
        }

        if (service instanceof ForkJoinPool pool) {
            return new ExecutorSnapshot(
                    true,
                    type,
                    pool.getPoolSize(),
                    pool.getActiveThreadCount(),
                    pool.getParallelism(),
                    pool.getQueuedTaskCount() > Integer.MAX_VALUE
                            ? Integer.MAX_VALUE : (int) pool.getQueuedTaskCount(),
                    -1L,
                    pool.getStealCount()
            );
        }

        return new ExecutorSnapshot(true, type, -1, -1, -1, -1, -1L, -1L);
    }

    public static ExecutorSnapshot unavailable() {
        return new ExecutorSnapshot(false, "N/D", -1, -1, -1, -1, -1L, -1L);
    }
}
