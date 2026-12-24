package dev.asf.controlplane;

import dev.asf.agentexecution.core.application.mergenexttask.MergeNextTaskCommand;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Merges the changes of the tasks of plans, on threads of its own: a merge creates a sandbox, and nothing else waits for
 * that. A tick only starts threads, so it returns at once. A merge whose control plane stopped is taken over when its
 * time is up.
 */
@Component
class MergeSweep {

    private final CommandBus commands;
    private final int parallelism;
    private final Semaphore free;
    private final ExecutorService executor;

    MergeSweep(
            CommandBus commands,
            @Value("${asf.task-merges.sweep-interval}") Duration interval,
            @Value("${asf.task-merges.lease}") Duration lease,
            @Value("${asf.task-merges.parallelism}") int parallelism) {
        if (!interval.isPositive()) {
            throw new IllegalArgumentException("asf.task-merges.sweep-interval must be above zero: " + interval);
        }
        if (!lease.isPositive()) {
            throw new IllegalArgumentException("asf.task-merges.lease must be above zero: " + lease);
        }
        if (parallelism < 1) {
            throw new IllegalArgumentException("asf.task-merges.parallelism must be at least 1: " + parallelism);
        }
        this.commands = commands;
        this.parallelism = parallelism;
        this.free = new Semaphore(parallelism);
        this.executor =
                Executors.newFixedThreadPool(parallelism, Thread.ofPlatform().name("merge-", 1).factory());
    }

    @Scheduled(fixedRateString = "${asf.task-merges.sweep-interval}")
    void sweep() {
        for (int i = 0; i < parallelism && free.tryAcquire(); i++) {
            executor.execute(this::mergeAllDue);
        }
    }

    private void mergeAllDue() {
        try {
            while (commands.push(new MergeNextTaskCommand()).isSuccess()) {
                // The next one.
            }
        } catch (RuntimeException e) {
            // The merge is still pending and is claimed again when its time is up.
            LoggerFactory.getLogger(MergeSweep.class).warn("A merge could not be recorded", e);
        } finally {
            free.release();
        }
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
