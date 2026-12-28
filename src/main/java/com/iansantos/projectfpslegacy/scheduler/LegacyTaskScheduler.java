package com.iansantos.projectfpslegacy.scheduler;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Bounded, priority-based worker pool for independent Project FPS Legacy computations.
 *
 * <p>Tasks submitted here must operate only on immutable data captured safely by the caller.
 * They must not access or mutate live Minecraft world, entity, client, or rendering objects.
 * Results must be validated and applied on the appropriate Minecraft thread.</p>
 *
 * <p>The queue capacity limits waiting tasks, not tasks already running. The executor's
 * priority queue is guarded by a semaphore so its otherwise-unbounded implementation
 * cannot accept more than the configured number of pending tasks.</p>
 */
public final class LegacyTaskScheduler implements AutoCloseable {
    private final int workerCount;
    private final int queueCapacity;
    private final Semaphore queueSlots;
    private final AtomicLong sequence = new AtomicLong();
    private final AtomicBoolean closed = new AtomicBoolean();

    private final LongAdder submittedTasks = new LongAdder();
    private final LongAdder startedTasks = new LongAdder();
    private final LongAdder completedTasks = new LongAdder();
    private final LongAdder failedTasks = new LongAdder();
    private final LongAdder rejectedTasks = new LongAdder();
    private final LongAdder cancelledTasks = new LongAdder();
    private final LongAdder totalExecutionNanos = new LongAdder();
    private final AtomicInteger activeTasks = new AtomicInteger();

    private final ThreadPoolExecutor executor;

    public LegacyTaskScheduler(int workerCount, int queueCapacity) {
        if (workerCount < 1) {
            throw new IllegalArgumentException("workerCount must be at least 1");
        }
        if (queueCapacity < 1) {
            throw new IllegalArgumentException("queueCapacity must be at least 1");
        }

        this.workerCount = workerCount;
        this.queueCapacity = queueCapacity;
        this.queueSlots = new Semaphore(queueCapacity);

        AtomicInteger threadIds = new AtomicInteger();
        ThreadFactory threadFactory = runnable -> {
            Thread thread = new Thread(
                    runnable,
                    "ProjectFPSLegacy-Worker-" + threadIds.incrementAndGet()
            );
            thread.setDaemon(true);
            return thread;
        };

        this.executor = new ThreadPoolExecutor(
                workerCount,
                workerCount,
                0L,
                TimeUnit.MILLISECONDS,
                new PriorityBlockingQueue<>(),
                threadFactory
        );
    }

    /**
     * Submits a computation. The returned Future supports cancellation.
     *
     * @throws RejectedExecutionException when the scheduler is closed or its pending queue is full
     */
    public <T> Future<T> submit(TaskPriority priority, Callable<T> computation) {
        Objects.requireNonNull(priority, "priority");
        Objects.requireNonNull(computation, "computation");

        if (closed.get()) {
            rejectedTasks.increment();
            throw new RejectedExecutionException("Project FPS Legacy scheduler is closed");
        }

        if (!queueSlots.tryAcquire()) {
            rejectedTasks.increment();
            throw new RejectedExecutionException("Project FPS Legacy task queue is full");
        }

        PrioritizedTask<T> task = new PrioritizedTask<>(
                priority,
                sequence.getAndIncrement(),
                computation
        );

        submittedTasks.increment();
        try {
            executor.execute(task);
            return task;
        } catch (RejectedExecutionException exception) {
            submittedTasks.decrement();
            rejectedTasks.increment();
            task.releaseQueueSlot();
            throw exception;
        }
    }

    public SchedulerSnapshot snapshot() {
        long started = startedTasks.sum();
        double averageExecutionTimeMs = started == 0L
                ? 0.0
                : totalExecutionNanos.sum() / (double) started / 1_000_000.0;

        return new SchedulerSnapshot(
                workerCount,
                executor.getPoolSize(),
                activeTasks.get(),
                executor.getQueue().size(),
                queueCapacity,
                submittedTasks.sum(),
                started,
                completedTasks.sum(),
                failedTasks.sum(),
                rejectedTasks.sum(),
                cancelledTasks.sum(),
                averageExecutionTimeMs,
                closed.get()
        );
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }

        List<Runnable> pendingTasks = executor.shutdownNow();
        for (Runnable pendingTask : pendingTasks) {
            if (pendingTask instanceof LegacyTaskScheduler.PrioritizedTask<?> task) {
                task.releaseQueueSlot();
                task.cancel(false);
            }
        }
    }

    private final class PrioritizedTask<T> extends FutureTask<T>
            implements Comparable<PrioritizedTask<?>> {
        private final TaskPriority priority;
        private final long sequenceNumber;
        private final AtomicBoolean queueSlotReleased = new AtomicBoolean();

        private PrioritizedTask(
                TaskPriority priority,
                long sequenceNumber,
                Callable<T> computation
        ) {
            super(computation);
            this.priority = priority;
            this.sequenceNumber = sequenceNumber;
        }

        @Override
        public int compareTo(PrioritizedTask<?> other) {
            int priorityComparison = Integer.compare(
                    priority.order(),
                    other.priority.order()
            );
            return priorityComparison != 0
                    ? priorityComparison
                    : Long.compare(sequenceNumber, other.sequenceNumber);
        }

        @Override
        public void run() {
            releaseQueueSlot();
            startedTasks.increment();
            activeTasks.incrementAndGet();
            long startNanos = System.nanoTime();

            try {
                super.run();
            } finally {
                totalExecutionNanos.add(Math.max(0L, System.nanoTime() - startNanos));
                activeTasks.decrementAndGet();
            }
        }

        @Override
        protected void done() {
            if (isCancelled()) {
                cancelledTasks.increment();
                return;
            }

            try {
                get();
                completedTasks.increment();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                failedTasks.increment();
            } catch (ExecutionException exception) {
                failedTasks.increment();
            } catch (CancellationException exception) {
                cancelledTasks.increment();
            }
        }

        @Override
        public boolean cancel(boolean mayInterruptIfRunning) {
            boolean cancelled = super.cancel(mayInterruptIfRunning);
            if (cancelled && executor.remove(this)) {
                releaseQueueSlot();
            }
            return cancelled;
        }

        private void releaseQueueSlot() {
            if (queueSlotReleased.compareAndSet(false, true)) {
                queueSlots.release();
            }
        }
    }
}
