package dev.asf.agentworker.runtime;

import dev.asf.agentworker.core.application.workonce.WorkOnceCommand;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

/** Runs several workers side by side. On shutdown, unfinished runs are left for another worker. */
class WorkerPool implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(WorkerPool.class);

    private final CommandBus commands;
    private final ExecutorService executor;
    private final int concurrency;
    private final Duration pollInterval;
    private volatile boolean running;

    WorkerPool(CommandBus commands, ExecutorService executor, int concurrency, Duration pollInterval) {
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
        while (running) {
            try {
                var response = commands.push(new WorkOnceCommand());
                if (!response.isSuccess()) {
                    return;
                }
                if (!(Boolean) response.getResponse()) {
                    Thread.sleep(pollInterval);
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
            Thread.sleep(pollInterval.multipliedBy(5));
            return true;
        } catch (InterruptedException _) {
            return false;
        }
    }

    @Override
    public void stop() {
        running = false;
        executor.shutdownNow();
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
