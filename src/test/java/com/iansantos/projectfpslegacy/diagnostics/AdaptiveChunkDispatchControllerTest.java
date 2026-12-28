package com.iansantos.projectfpslegacy.diagnostics;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AdaptiveChunkDispatchControllerTest {
    private static ExecutorSnapshot executor(int active, int queued, int maximum) {
        return new ExecutorSnapshot(
                true,
                "ThreadPoolExecutor",
                Math.max(active, 0),
                active,
                maximum,
                queued,
                0L,
                -1L
        );
    }

    @Test
    void appliesOneWorkerOfHeadroomAfterSustainedSlowFrames() {
        AdaptiveChunkDispatchController controller = new AdaptiveChunkDispatchController();

        for (int i = 0; i < 8; i++) {
            controller.update(100_000_000L, executor(0, 0, 4));
        }

        var state = controller.snapshot(executor(3, 0, 4));
        assertEquals(4, state.maximumWorkers());
        assertEquals(3, state.targetConcurrentTasks());
        assertTrue(controller.shouldDefer(3, 0, 4));
        assertFalse(controller.shouldDefer(2, 0, 4));
    }

    @Test
    void severeSustainedPressureReducesTheTaskBudgetFurther() {
        AdaptiveChunkDispatchController controller = new AdaptiveChunkDispatchController();

        for (int i = 0; i < 4; i++) {
            controller.update(150_000_000L, executor(0, 0, 4));
        }

        assertEquals(2, controller.snapshot(executor(2, 0, 4)).targetConcurrentTasks());
        assertTrue(controller.shouldDefer(1, 1, 4));
        assertFalse(controller.shouldDefer(1, 0, 4));
    }

    @Test
    void restoresFullConcurrencyOnlyAfterSustainedRecovery() {
        AdaptiveChunkDispatchController controller = new AdaptiveChunkDispatchController();

        for (int i = 0; i < 8; i++) {
            controller.update(100_000_000L, executor(0, 0, 4));
        }
        assertEquals(3, controller.snapshot(executor(0, 0, 4)).targetConcurrentTasks());

        for (int i = 0; i < 29; i++) {
            controller.update(50_000_000L, executor(0, 0, 4));
        }
        assertEquals(3, controller.snapshot(executor(0, 0, 4)).targetConcurrentTasks());

        controller.update(50_000_000L, executor(0, 0, 4));
        assertEquals(4, controller.snapshot(executor(0, 0, 4)).targetConcurrentTasks());
    }

    @Test
    void disablingTheControllerImmediatelyRestoresVanillaConcurrency() {
        AdaptiveChunkDispatchController controller = new AdaptiveChunkDispatchController();

        for (int i = 0; i < 8; i++) {
            controller.update(100_000_000L, executor(0, 0, 4));
        }

        controller.setEnabled(false);

        assertFalse(controller.shouldDefer(4, 0, 4));
        assertEquals(4, controller.snapshot(executor(4, 0, 4)).targetConcurrentTasks());
    }

    @Test
    void unknownOrSingleWorkerExecutorsAreNeverThrottled() {
        AdaptiveChunkDispatchController controller = new AdaptiveChunkDispatchController();

        for (int i = 0; i < 20; i++) {
            controller.update(200_000_000L, executor(0, 0, 1));
        }
        assertFalse(controller.shouldDefer(1, 4, 1));

        controller.update(200_000_000L, ExecutorSnapshot.unavailable());
        assertFalse(controller.shouldDefer(4, 4, -1));
    }
}
