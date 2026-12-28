package com.iansantos.projectfpslegacy.cache;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Thread-safe, entry-bounded LRU cache for compact immutable calculation results.
 *
 * <p>Null keys and values are not supported. The maximum entry count is always
 * enforced; callers should keep cached values compact because this cache does
 * not estimate the byte size of arbitrary objects.</p>
 */
public final class BoundedLruCache<K, V> {
    private final int capacity;
    private final LinkedHashMap<K, V> entries;

    private long hits;
    private long misses;
    private long evictions;

    public BoundedLruCache(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be at least 1");
        }
        this.capacity = capacity;
        this.entries = new LinkedHashMap<>(16, 0.75f, true);
    }

    /**
     * Returns the cached value, or null when absent. Updates hit/miss counters.
     */
    public synchronized V get(K key) {
        Objects.requireNonNull(key, "key");
        V value = entries.get(key);
        if (value == null) {
            misses++;
        } else {
            hits++;
        }
        return value;
    }

    /**
     * Looks up a value without changing hit/miss counters. Used only for
     * race-safe rechecks after a concurrent computation has been registered.
     */
    public synchronized V peek(K key) {
        Objects.requireNonNull(key, "key");
        return entries.get(key);
    }

    public synchronized void put(K key, V value) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");

        entries.put(key, value);
        if (entries.size() > capacity) {
            Iterator<Map.Entry<K, V>> iterator = entries.entrySet().iterator();
            if (iterator.hasNext()) {
                iterator.next();
                iterator.remove();
                evictions++;
            }
        }
    }

    /**
     * Clears values and resets statistics. In-flight async computations are
     * managed by AsyncComputationCache and are not controlled by this method.
     */
    public synchronized void clear() {
        entries.clear();
        hits = 0L;
        misses = 0L;
        evictions = 0L;
    }

    public synchronized CacheSnapshot snapshot() {
        return new CacheSnapshot(capacity, entries.size(), 0, hits, misses, evictions);
    }
}
