package com.iansantos.projectfpslegacy.cache;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BoundedLruCacheTest {
    @Test
    void evictsLeastRecentlyUsedEntryWhenCapacityIsReached() {
        BoundedLruCache<String, Integer> cache = new BoundedLruCache<>(2);

        cache.put("a", 1);
        cache.put("b", 2);
        assertEquals(1, cache.get("a"));

        cache.put("c", 3);

        assertEquals(1, cache.peek("a"));
        assertNull(cache.peek("b"));
        assertEquals(3, cache.peek("c"));

        CacheSnapshot snapshot = cache.snapshot();
        assertEquals(2, snapshot.entries());
        assertEquals(1, snapshot.hits());
        assertEquals(1, snapshot.evictions());
    }

    @Test
    void replacingAnEntryDoesNotEvictAnotherEntry() {
        BoundedLruCache<String, Integer> cache = new BoundedLruCache<>(2);

        cache.put("a", 1);
        cache.put("b", 2);
        cache.put("a", 10);

        assertEquals(10, cache.get("a"));
        assertEquals(2, cache.get("b"));
        assertEquals(0, cache.snapshot().evictions());
    }

    @Test
    void rejectsInvalidCapacityAndNullValues() {
        assertThrows(IllegalArgumentException.class, () -> new BoundedLruCache<>(0));

        BoundedLruCache<String, Integer> cache = new BoundedLruCache<>(1);
        assertThrows(NullPointerException.class, () -> cache.put("key", null));
        assertThrows(NullPointerException.class, () -> cache.get(null));
    }
}
