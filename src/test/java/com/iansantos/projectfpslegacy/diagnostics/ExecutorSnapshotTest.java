package com.iansantos.projectfpslegacy.diagnostics;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ExecutorSnapshotTest {
    @Test
    void readsThreadPoolExecutorStatisticsWithoutChangingItsConfiguration() throws Exception {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                1, 3, 30L, TimeUnit.SECONDS, new LinkedBlockingQueue<>()
        );
        CountDownLatch taskStarted = new CountDownLatch(1);
        CountDownLatch releaseTask = new CountDownLatch(1);

        try {
            pool.execute(() -> {
                taskStarted.countDown();
                try {
                    releaseTask.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            });

            assertTrue(taskStarted.await(3, TimeUnit.SECONDS));

            ExecutorSnapshot snapshot = ExecutorSnapshot.capture(pool);

            assertTrue(snapshot.available());
            assertEquals("ThreadPoolExecutor", snapshot.executorType());
            assertEquals(1, snapshot.currentWorkers());
            assertEquals(1, snapshot.activeWorkers());
            assertEquals(3, snapshot.maximumWorkers());
            assertEquals(0, snapshot.queuedTasks());
            assertEquals(0, pool.getQueue().size());
            assertEquals(3, pool.getMaximumPoolSize());
        } finally {
            releaseTask.countDown();
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(3, TimeUnit.SECONDS));
        }
    }

    @Test
    void handlesNullAsUnavailable() {
        ExecutorSnapshot snapshot = ExecutorSnapshot.capture(null);

        assertFalse(snapshot.available());
        assertEquals("N/D", snapshot.executorType());
        assertEquals(-1, snapshot.maximumWorkers());
    }
}
