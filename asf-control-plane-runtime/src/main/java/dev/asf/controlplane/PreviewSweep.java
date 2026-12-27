package dev.asf.controlplane;

import dev.asf.preview.core.application.advancepreview.AdvancePreviewCommand;
import dev.asf.preview.core.application.claimpreview.ClaimPreviewCommand;
import dev.asf.preview.core.application.renewpreview.RenewPreviewCommand;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Looks after the previews, on threads of its own: a start takes minutes. A tick only claims and renews, so it returns
 * at once.
 */
@Component
class PreviewSweep {

    /** Starts of two previews and their replacements, and looks at others meanwhile. */
    private static final int PARALLELISM = 4;

    private final CommandBus commands;
    private final ExecutorService executor =
            Executors.newFixedThreadPool(PARALLELISM, Thread.ofPlatform().name("preview-", 1).factory());
    private final Set<UUID> running = ConcurrentHashMap.newKeySet();

    PreviewSweep(CommandBus commands, @Value("${asf.preview.sweep-interval}") Duration interval) {
        if (!interval.isPositive()) {
            throw new IllegalArgumentException("asf.preview.sweep-interval must be above zero: " + interval);
        }
        this.commands = commands;
    }

    @Scheduled(fixedRateString = "${asf.preview.sweep-interval}")
    void sweep() {
        running.forEach(id -> commands.push(new RenewPreviewCommand(id)));
        while (running.size() < PARALLELISM) {
            var response = commands.push(new ClaimPreviewCommand());
            if (!(response.getResponse() instanceof UUID id)) {
                return;
            }
            running.add(id);
            executor.execute(() -> advance(id));
        }
    }

    private void advance(UUID id) {
        try {
            commands.push(new AdvancePreviewCommand(id));
        } catch (RuntimeException e) {
            // The claim ends by itself, and the preview is looked at again.
            LoggerFactory.getLogger(PreviewSweep.class).warn("Could not look after preview {}", id, e);
        } finally {
            running.remove(id);
        }
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
