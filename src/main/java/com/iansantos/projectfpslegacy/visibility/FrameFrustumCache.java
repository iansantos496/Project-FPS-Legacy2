package com.iansantos.projectfpslegacy.visibility;

import java.util.Arrays;

/**
 * Experimental identity cache for repeated vanilla frustum checks.
 *
 * <p>Only exact (Frustum instance, Box instance) pairs are cached, and only
 * while one WorldRenderer.render invocation is active. Results are invalidated
 * if that Frustum is repositioned or its projection matrices are reinitialized.
 * The cache never reuses decisions across render passes or threads.</p>
 *
 * <p>The fixed-size direct-mapped table may replace entries on collision. A
 * collision can reduce the hit rate, but cannot return another pair's result.</p>
 *
 * <p>Disabled by default: its benefit depends on repeated object-identity
 * queries in the actual scene and must be measured on the target renderer.</p>
 */
public final class FrameFrustumCache {
    public static final FrameFrustumCache INSTANCE = new FrameFrustumCache();

    private static final int CAPACITY = 256;
    private static final int INDEX_MASK = CAPACITY - 1;

    private final Object[] frustums = new Object[CAPACITY];
    private final Object[] boxes = new Object[CAPACITY];
    private final boolean[] visibility = new boolean[CAPACITY];

    private volatile boolean enabled;
    private volatile Thread ownerThread;

    private int entries;
    private long hits;
    private long misses;
    private long collisions;
    private long invalidations;

    // Package-private constructor keeps unit tests isolated from the singleton.
    FrameFrustumCache() {
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        ownerThread = null;
        clearEntries();
        resetCounters();
    }

    /** Starts a fresh, frame-scoped cache for the WorldRenderer render pass. */
    public void beginWorldRender() {
        ownerThread = null;
        if (!enabled) {
            return;
        }

        clearEntries();
        ownerThread = Thread.currentThread();
    }

    /** Ends the cache lifetime. No result is valid after this point. */
    public void endWorldRender() {
        if (ownerThread == Thread.currentThread()) {
            ownerThread = null;
        }
    }

    /**
     * Returns Boolean.TRUE/FALSE on an exact cache hit, or null on a miss.
     * Off-thread calls bypass the cache and do not touch its counters.
     */
    public Boolean find(Object frustum, Object box) {
        if (!enabled || frustum == null || box == null
                || ownerThread != Thread.currentThread()) {
            return null;
        }

        int slot = slotFor(frustum, box);
        if (frustums[slot] == frustum && boxes[slot] == box) {
            hits++;
            return visibility[slot] ? Boolean.TRUE : Boolean.FALSE;
        }

        misses++;
        return null;
    }

    /** Stores a vanilla result after the original frustum method completes. */
    public void store(Object frustum, Object box, boolean visible) {
        if (!enabled || frustum == null || box == null
                || ownerThread != Thread.currentThread()) {
            return;
        }

        int slot = slotFor(frustum, box);
        Object oldFrustum = frustums[slot];
        Object oldBox = boxes[slot];

        if (oldFrustum == null || oldBox == null) {
            entries++;
        } else if (oldFrustum != frustum || oldBox != box) {
            collisions++;
        }

        frustums[slot] = frustum;
        boxes[slot] = box;
        visibility[slot] = visible;
    }

    /**
     * Invalidates every cached box for one Frustum when its position or
     * projection changes during the active WorldRenderer render pass.
     */
    public void invalidateFrustum(Object frustum) {
        if (!enabled || frustum == null || ownerThread != Thread.currentThread()) {
            return;
        }

        for (int i = 0; i < CAPACITY; i++) {
            if (frustums[i] == frustum) {
                frustums[i] = null;
                boxes[i] = null;
                visibility[i] = false;
                entries = Math.max(0, entries - 1);
                invalidations++;
            }
        }
    }

    /** Clears counters and currently retained references. */
    public void reset() {
        clearEntries();
        resetCounters();
    }

    public Snapshot snapshot() {
        long lookups = hits + misses;
        double hitRate = lookups == 0L ? 0.0 : hits * 100.0 / lookups;
        return new Snapshot(enabled, hits, misses, collisions, invalidations, entries, hitRate);
    }

    private void clearEntries() {
        Arrays.fill(frustums, null);
        Arrays.fill(boxes, null);
        Arrays.fill(visibility, false);
        entries = 0;
    }

    private void resetCounters() {
        hits = 0L;
        misses = 0L;
        collisions = 0L;
        invalidations = 0L;
    }

    static int slotFor(Object frustum, Object box) {
        int hash = 31 * System.identityHashCode(frustum) + System.identityHashCode(box);
        return hash & INDEX_MASK;
    }

    public record Snapshot(
            boolean enabled,
            long hits,
            long misses,
            long collisions,
            long invalidations,
            int entries,
            double hitRatePercent
    ) {
        public long lookups() {
            return hits + misses;
        }
    }
}
