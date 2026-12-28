package dev.asf.controlplane;

import dev.asf.channels.core.application.advancenotice.AdvanceNoticeCommand;
import dev.asf.channels.core.application.claimnotice.ClaimNoticeCommand;
import dev.asf.channels.core.application.renewnotice.RenewNoticeCommand;
import jakarta.annotation.PreDestroy;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Brings the messages of notices in line, on threads of its own: Slack takes as long as it takes. A tick only renews the
 * claims and starts idle threads, each of which goes on until nothing is due.
 */
@Component
class NotificationSweep {

    private static final int PARALLELISM = 4;

    private final CommandBus commands;
    private final boolean enabled;
    private final ExecutorService executor =
            Executors.newFixedThreadPool(PARALLELISM, Thread.ofPlatform().name("notify-", 1).factory());
    private final AtomicInteger busy = new AtomicInteger();
    private final Set<UUID> held = ConcurrentHashMap.newKeySet();

    NotificationSweep(CommandBus commands, ChannelsSettings settings) {
        this.commands = commands;
        this.enabled = settings.slack().isPresent();
    }

    @Scheduled(fixedRateString = "${asf.notifications.sweep-interval}")
    void sweep() {
        if (!enabled) {
            return;
        }
        held.forEach(id -> commands.push(new RenewNoticeCommand(id)));
        wake();
    }

    /** Looks at what is due without waiting for the next tick. */
    void wake() {
        while (enabled) {
            var running = busy.get();
            if (running >= PARALLELISM) {
                return;
            }
            if (busy.compareAndSet(running, running + 1)) {
                try {
                    executor.execute(this::work);
                } catch (RejectedExecutionException e) {
                    // The process is stopping.
                    busy.decrementAndGet();
                    return;
                }
            }
        }
    }

    private void work() {
        try {
            while (!executor.isShutdown()
                    && commands.push(new ClaimNoticeCommand()).getResponse() instanceof UUID id) {
                held.add(id);
                try {
                    commands.push(new AdvanceNoticeCommand(id));
                } finally {
                    held.remove(id);
                }
            }
        } catch (RuntimeException e) {
            // The claim ends by itself, and the notice is looked at again.
            LoggerFactory.getLogger(NotificationSweep.class).warn("Could not send notifications", e);
        } finally {
            busy.decrementAndGet();
        }
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
