package com.iansantos.projectfpslegacy.cache;

import com.iansantos.projectfpslegacy.scheduler.LegacyTaskScheduler;
import com.iansantos.projectfpslegacy.scheduler.TaskPriority;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class AsyncComputationCacheTest {
    @Test
    void cachesCompletedResultsAndAvoidsRecomputing() throws Exception {
        try (LegacyTaskScheduler scheduler = new LegacyTaskScheduler(1, 8)) {
            AsyncComputationCache<String, Integer> cache =
                    new AsyncComputationCache<>(scheduler, 8);
            AtomicInteger computations = new AtomicInteger();

            int first = cache.getOrCompute(
                    "section-A",
                    TaskPriority.NORMAL,
                    computations::incrementAndGet
            ).get(5, TimeUnit.SECONDS);

            int second = cache.getOrCompute(
                    "section-A",
                    TaskPriority.NORMAL,
                    computations::incrementAndGet
            ).get(5, TimeUnit.SECONDS);

            assertEquals(1, first);
            assertEquals(1, second);
            assertEquals(1, computations.get());
            assertEquals(1, cache.snapshot().entries());
            assertEquals(1, cache.snapshot().hits());
        }
    }

    @Test
    void coalescesConcurrentRequestsForTheSameKey() throws Exception {
        try (LegacyTaskScheduler scheduler = new LegacyTaskScheduler(1, 8)) {
            AsyncComputationCache<String, Integer> cache =
                    new AsyncComputationCache<>(scheduler, 8);
            AtomicInteger computations = new AtomicInteger();
            CountDownLatch computationStarted = new CountDownLatch(1);
            CountDownLatch releaseComputation = new CountDownLatch(1);

            var first = cache.getOrCompute("same-key", TaskPriority.NORMAL, () -> {
                computations.incrementAndGet();
                computationStarted.countDown();
                assertTrue(releaseComputation.await(5, TimeUnit.SECONDS));
                return 42;
            });

            assertTrue(computationStarted.await(5, TimeUnit.SECONDS));

            var second = cache.getOrCompute("same-key", TaskPriority.HIGH, () -> {
                computations.incrementAndGet();
                return 99;
            });

            releaseComputation.countDown();

            assertEquals(42, first.get(5, TimeUnit.SECONDS));
            assertEquals(42, second.get(5, TimeUnit.SECONDS));
            assertEquals(1, computations.get());
        }
    }

    @Test
    void clearPreventsOldInFlightWorkFromRepopulatingTheNewGeneration() throws Exception {
        try (LegacyTaskScheduler scheduler = new LegacyTaskScheduler(1, 8)) {
            AsyncComputationCache<String, Integer> cache =
                    new AsyncComputationCache<>(scheduler, 8);
            CountDownLatch computationStarted = new CountDownLatch(1);
            CountDownLatch releaseComputation = new CountDownLatch(1);

            var oldRequest = cache.getOrCompute("world-section", TaskPriority.NORMAL, () -> {
                computationStarted.countDown();
                assertTrue(releaseComputation.await(5, TimeUnit.SECONDS));
                return 1;
            });

            assertTrue(computationStarted.await(5, TimeUnit.SECONDS));
            cache.clear();

            var newRequest = cache.getOrCompute(
                    "world-section",
                    TaskPriority.NORMAL,
                    () -> 2
            );

            releaseComputation.countDown();

            assertEquals(1, oldRequest.get(5, TimeUnit.SECONDS));
            assertEquals(2, newRequest.get(5, TimeUnit.SECONDS));
            assertEquals(1, cache.snapshot().entries());
        }
    }
}
