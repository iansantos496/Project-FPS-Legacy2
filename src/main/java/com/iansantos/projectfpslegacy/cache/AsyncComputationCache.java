package com.iansantos.projectfpslegacy.cache;

import com.iansantos.projectfpslegacy.scheduler.LegacyTaskScheduler;
import com.iansantos.projectfpslegacy.scheduler.TaskPriority;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;

/**
 * Bounded memoization for pure computations executed by LegacyTaskScheduler.
 *
 * <p>Keys must include every input that can affect a result (for example, a
 * world/session generation, section coordinates, and a data revision). Values
 * must be compact and immutable. Computations must only use immutable data
 * captured safely by the caller; they must never access live Minecraft world,
 * entity, client, or rendering objects.</p>
 *
 * <p>Concurrent requests for the same key and generation share one computation.
 * Clearing the cache advances its generation so old in-flight computations
 * cannot repopulate the new cache generation or be joined by new requests.</p>
 */
public final class AsyncComputationCache<K, V> {
    private final LegacyTaskScheduler scheduler;
    private final BoundedLruCache<K, V> cache;
    private final ConcurrentHashMap<GenerationKey<K>, CompletableFuture<V>> inFlight =
            new ConcurrentHashMap<>();
    private final Object generationLock = new Object();

    private long generation;

    public AsyncComputationCache(LegacyTaskScheduler scheduler, int capacity) {
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.cache = new BoundedLruCache<>(capacity);
    }

    /**
     * Returns a future for a cached value or a scheduled pure computation.
     * Cancelling the returned dependent future does not cancel shared work.
     *
     * @throws NullPointerException for a null key, priority, or computation
     */
    public CompletableFuture<V> getOrCompute(
            K key,
            TaskPriority priority,
            Callable<V> computation
    ) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(priority, "priority");
        Objects.requireNonNull(computation, "computation");

        V cached = cache.get(key);
        if (cached != null) {
            return CompletableFuture.completedFuture(cached);
        }

        final long requestGeneration;
        synchronized (generationLock) {
            requestGeneration = generation;
        }

        GenerationKey<K> flightKey = new GenerationKey<>(requestGeneration, key);
        CompletableFuture<V> created = new CompletableFuture<>();
        CompletableFuture<V> existing = inFlight.putIfAbsent(flightKey, created);
        if (existing != null) {
            return existing.thenApply(value -> value);
        }

        // A previous computation may have populated the cache between the
        // initial miss and registration in the in-flight map.
        V racedValue = cache.peek(key);
        if (racedValue != null) {
            inFlight.remove(flightKey, created);
            created.complete(racedValue);
            return created.thenApply(value -> value);
        }

        try {
            scheduler.submit(priority, () -> {
                try {
                    V result = Objects.requireNonNull(
                            computation.call(),
                            "cached computation returned null"
                    );

                    synchronized (generationLock) {
                        if (generation == requestGeneration) {
                            cache.put(key, result);
                        }
                    }

                    created.complete(result);
                    return null;
                } catch (Exception exception) {
                    created.completeExceptionally(exception);
                    throw exception;
                } catch (Error error) {
                    created.completeExceptionally(error);
                    throw error;
                } finally {
                    inFlight.remove(flightKey, created);
                }
            });
        } catch (RejectedExecutionException exception) {
            inFlight.remove(flightKey, created);
            created.completeExceptionally(exception);
        }

        return created.thenApply(value -> value);
    }

    /**
     * Invalidates cached values and advances the generation. Existing callers
     * may still receive their already-running result, but it cannot be stored.
     */
    public void clear() {
        synchronized (generationLock) {
            generation++;
            cache.clear();
        }
    }

    public CacheSnapshot snapshot() {
        CacheSnapshot cacheSnapshot = cache.snapshot();
        return new CacheSnapshot(
                cacheSnapshot.capacity(),
                cacheSnapshot.entries(),
                inFlight.size(),
                cacheSnapshot.hits(),
                cacheSnapshot.misses(),
                cacheSnapshot.evictions()
        );
    }

    private record GenerationKey<K>(long generation, K key) {
    }
}
