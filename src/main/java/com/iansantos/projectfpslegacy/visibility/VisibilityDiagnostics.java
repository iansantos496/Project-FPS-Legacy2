package com.iansantos.projectfpslegacy.visibility;

/**
 * Opt-in telemetry for vanilla frustum checks.
 *
 * <p>Instrumentation is disabled by default. When enabled, it counts only
 * Frustum.isVisible(Box) calls made on the thread that entered the corresponding
 * MinecraftClient.render frame. Calls made on unrelated worker threads are
 * intentionally ignored, so this telemetry never introduces cross-thread
 * aggregation or synchronization into the rendering path.</p>
 *
 * <p>This class observes vanilla decisions only. It does not alter visibility,
 * remove render objects, or perform additional frustum tests.</p>
 */
public final class VisibilityDiagnostics {
    public static final VisibilityDiagnostics INSTANCE = new VisibilityDiagnostics();

    private final VisibilityFrameRecorder recorder = new VisibilityFrameRecorder();
    private final ThreadLocal<FrameCounters> frameCounters =
            ThreadLocal.withInitial(FrameCounters::new);

    private volatile boolean enabled;

    private VisibilityDiagnostics() {
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        FrameCounters counters = frameCounters.get();
        counters.end();
        recorder.reset();
    }

    public void beginFrame() {
        if (!enabled) {
            return;
        }

        frameCounters.get().begin();
    }

    public void recordFrustumResult(boolean visible) {
        if (!enabled) {
            return;
        }

        FrameCounters counters = frameCounters.get();
        if (!counters.active) {
            return;
        }

        counters.queries++;
        if (visible) {
            counters.visible++;
        } else {
            counters.culled++;
        }
    }

    public void endFrame() {
        if (!enabled) {
            return;
        }

        FrameCounters counters = frameCounters.get();
        if (!counters.active) {
            return;
        }

        recorder.recordFrame(counters.queries, counters.visible, counters.culled);
        counters.end();
    }

    public void reset() {
        recorder.reset();
        frameCounters.get().end();
    }

    public Snapshot snapshot() {
        return new Snapshot(enabled, recorder.snapshot());
    }

    public record Snapshot(boolean enabled, VisibilityMetrics metrics) {
    }

    private static final class FrameCounters {
        private long queries;
        private long visible;
        private long culled;
        private boolean active;

        private void begin() {
            queries = 0L;
            visible = 0L;
            culled = 0L;
            active = true;
        }

        private void end() {
            active = false;
        }
    }
}
