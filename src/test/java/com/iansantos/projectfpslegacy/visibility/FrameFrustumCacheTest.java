package com.iansantos.projectfpslegacy.visibility;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FrameFrustumCacheTest {
    @Test
    void cacheIsDisabledByDefault() {
        FrameFrustumCache cache = new FrameFrustumCache();

        cache.beginWorldRender();
        assertNull(cache.find(new Object(), new Object()));
        assertEquals(0L, cache.snapshot().lookups());
        cache.endWorldRender();
    }

    @Test
    void returnsExactIdentityPairResultWithinOneRenderPass() {
        FrameFrustumCache cache = new FrameFrustumCache();
        cache.setEnabled(true);
        cache.beginWorldRender();

        Object frustum = new Object();
        Object box = new Object();

        assertNull(cache.find(frustum, box));
        cache.store(frustum, box, false);

        assertSame(Boolean.FALSE, cache.find(frustum, box));
        assertEquals(1L, cache.snapshot().hits());
        assertEquals(1L, cache.snapshot().misses());
        cache.endWorldRender();
    }

    @Test
    void differentFrustumOrBoxIdentityNeverReusesAnotherResult() {
        FrameFrustumCache cache = new FrameFrustumCache();
        cache.setEnabled(true);
        cache.beginWorldRender();

        Object frustumA = new Object();
        Object frustumB = new Object();
        Object boxA = new Object();
        Object boxB = new Object();

        cache.find(frustumA, boxA);
        cache.store(frustumA, boxA, true);

        assertNull(cache.find(frustumB, boxA));
        assertNull(cache.find(frustumA, boxB));
        assertEquals(3L, cache.snapshot().misses());
        cache.endWorldRender();
    }

    @Test
    void cacheDoesNotServeResultsOnAnotherThread() throws Exception {
        FrameFrustumCache cache = new FrameFrustumCache();
        cache.setEnabled(true);
        cache.beginWorldRender();

        Object frustum = new Object();
        Object box = new Object();
        cache.find(frustum, box);
        cache.store(frustum, box, true);

        final Boolean[] result = new Boolean[1];
        Thread worker = new Thread(() -> result[0] = cache.find(frustum, box));
        worker.start();
        worker.join(3_000L);

        assertFalse(worker.isAlive());
        assertNull(result[0]);
        assertEquals(1L, cache.snapshot().misses());
        cache.endWorldRender();
    }

    @Test
    void resultsExpireAtTheEndOfEachWorldRenderPass() {
        FrameFrustumCache cache = new FrameFrustumCache();
        cache.setEnabled(true);

        Object frustum = new Object();
        Object box = new Object();

        cache.beginWorldRender();
        cache.find(frustum, box);
        cache.store(frustum, box, true);
        assertSame(Boolean.TRUE, cache.find(frustum, box));
        cache.endWorldRender();

        cache.beginWorldRender();
        assertNull(cache.find(frustum, box));
        assertEquals(1L, cache.snapshot().hits());
        assertEquals(2L, cache.snapshot().misses());
        cache.endWorldRender();
    }

    @Test
    void repositioningFrustumInvalidatesItsCachedBoxesOnly() {
        FrameFrustumCache cache = new FrameFrustumCache();
        cache.setEnabled(true);
        cache.beginWorldRender();

        Object frustumA = new Object();
        Object frustumB = new Object();
        Object boxA = new Object();
        Object boxB = new Object();

        cache.find(frustumA, boxA);
        cache.store(frustumA, boxA, true);
        cache.find(frustumB, boxB);
        cache.store(frustumB, boxB, false);

        cache.invalidateFrustum(frustumA);

        assertNull(cache.find(frustumA, boxA));
        assertSame(Boolean.FALSE, cache.find(frustumB, boxB));
        assertEquals(1L, cache.snapshot().invalidations());
        cache.endWorldRender();
    }

    @Test
    void collidingEntriesReplaceButNeverReturnAnotherPairResult() {
        FrameFrustumCache cache = new FrameFrustumCache();
        cache.setEnabled(true);
        cache.beginWorldRender();

        Object frustumA = new Object();
        Object boxA = new Object();
        Object frustumB = new Object();
        Object boxB = new Object();

        int slotA = FrameFrustumCache.slotFor(frustumA, boxA);
        int slotB = FrameFrustumCache.slotFor(frustumB, boxB);
        int attempts = 0;
        while (slotA != slotB && attempts++ < 100_000) {
            boxB = new Object();
            slotB = FrameFrustumCache.slotFor(frustumB, boxB);
        }
        assertEquals(slotA, slotB, "A direct-mapped collision should be found");

        cache.find(frustumA, boxA);
        cache.store(frustumA, boxA, true);
        cache.find(frustumB, boxB);
        cache.store(frustumB, boxB, false);

        assertNull(cache.find(frustumA, boxA));
        assertSame(Boolean.FALSE, cache.find(frustumB, boxB));
        assertEquals(1L, cache.snapshot().collisions());
        cache.endWorldRender();
    }
}
