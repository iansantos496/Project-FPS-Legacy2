package com.iansantos.projectfpslegacy.cache;

/** Immutable cache telemetry. */
public record CacheSnapshot(
        int capacity,
        int entries,
        int inFlight,
        long hits,
        long misses,
        long evictions
) {
}
