package dev.asf.agentworker.runtime;

import dev.asf.agentworker.core.application.workonce.WorkOnceCommand;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/**
 * Runs several workers side by side. On shutdown, it takes no new run and waits for those under way, up to the
 * shutdown limit; runs still going on then are interrupted and left for another worker.
 */
class WorkerPool implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(WorkerPool.class);

    private final CommandBus commands;
    private final ExecutorService executor;
    private final int concurrency;
    private final Duration pollInterval;
    private final Duration shutdownLimit;
    private final CountDownLatch stopRequested = new CountDownLatch(1);
    private final CountDownLatch loopsEnded;
    private volatile boolean running;

    WorkerPool(
            CommandBus commands,
            ExecutorService executor,
            int concurrency,
            Duration pollInterval,
            Duration shutdownLimit) {
        if (shutdownLimit == null || shutdownLimit.isZero() || shutdownLimit.isNegative()) {
            throw new IllegalArgumentException("asf.worker.shutdown-limit must be above zero, but is " + shutdownLimit);
        }
        this.shutdownLimit = shutdownLimit;
        this.loopsEnded = new CountDownLatch(concurrency);
        this.commands = commands;
        this.executor = executor;
        this.concurrency = concurrency;
        this.pollInterval = pollInterval;
    }

    @Override
    public void start() {
        running = true;
        for (int i = 0; i < concurrency; i++) {
            executor.submit(this::loop);
        }
    }

    private void loop() {
        try {
            work();
        } finally {
            loopsEnded.countDown();
        }
    }

    private void work() {
        while (running) {
            try {
                var response = commands.push(new WorkOnceCommand());
                if (!response.isSuccess()) {
                    return;
                }
                if (!(Boolean) response.getResponse() && stopRequested.await(pollInterval.toNanos(), TimeUnit.NANOSECONDS)) {
                    return;
                }
            } catch (InterruptedException _) {
                return;
            } catch (RuntimeException e) {
                log.warn("Worker could not process a run: {}", e.getMessage());
                if (!pause()) {
                    return;
                }
            }
        }
    }

    private boolean pause() {
        try {
            return !stopRequested.await(pollInterval.multipliedBy(5).toNanos(), TimeUnit.NANOSECONDS);
        } catch (InterruptedException _) {
            return false;
        }
    }

    /** Waits for the runs under way, up to the shutdown limit, then interrupts what is left. */
    @Override
    public void stop() {
        running = false;
        stopRequested.countDown();
        try {
            if (!loopsEnded.await(shutdownLimit.toNanos(), TimeUnit.NANOSECONDS)) {
                log.warn("Shutdown limit of {} reached: interrupting {} runs", shutdownLimit, loopsEnded.getCount());
            }
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        } finally {
            executor.shutdownNow();
        }
    }

    /** Waits in a thread of its own, so that the other beans of the phase are not held up. */
    @Override
    public void stop(Runnable callback) {
        running = false;
        stopRequested.countDown();
        Thread.ofPlatform().name("worker-pool-stop").start(() -> {
            try {
                stop();
            } finally {
                callback.run();
            }
        });
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
