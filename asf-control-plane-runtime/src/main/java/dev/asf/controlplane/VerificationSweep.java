package dev.asf.controlplane;

import dev.asf.quality.core.ClaimedVerification;
import dev.asf.quality.core.application.claimverification.ClaimVerificationCommand;
import dev.asf.quality.core.application.evaluateverification.EvaluateVerificationCommand;
import dev.asf.quality.core.application.removechecksandboxes.RemoveCheckSandboxesCommand;
import dev.asf.quality.core.application.renewverification.RenewVerificationCommand;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.Map;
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
 * Runs the verifications that wait, on threads of its own: a check takes minutes, and neither the delivery of events
 * nor another verification waits for it. A tick only claims and renews, so it returns at once.
 */
@Component
class VerificationSweep {

    private final CommandBus commands;
    private final int parallelism;
    private final ExecutorService executor;
    /** The claims that run here, with their attempt. */
    private final Map<UUID, Integer> running = new ConcurrentHashMap<>();

    VerificationSweep(
            CommandBus commands,
            @Value("${asf.verification.sweep-interval}") Duration interval,
            @Value("${asf.verification.parallelism}") int parallelism) {
        if (!interval.isPositive()) {
            throw new IllegalArgumentException("asf.verification.sweep-interval must be above zero: " + interval);
        }
        if (parallelism < 1) {
            throw new IllegalArgumentException("asf.verification.parallelism must be at least 1: " + parallelism);
        }
        this.commands = commands;
        this.parallelism = parallelism;
        this.executor = Executors.newFixedThreadPool(
                parallelism, Thread.ofPlatform().name("verification-", 1).factory());
    }

    @Scheduled(fixedRateString = "${asf.verification.sweep-interval}")
    void sweep() {
        running.forEach((id, attempt) -> commands.push(new RenewVerificationCommand(id, attempt)));
        commands.push(new RemoveCheckSandboxesCommand());
        while (running.size() < parallelism) {
            var response = commands.push(new ClaimVerificationCommand());
            if (!(response.getResponse() instanceof ClaimedVerification claimed)) {
                return;
            }
            running.put(claimed.id(), claimed.attempt());
            executor.execute(() -> evaluate(claimed));
        }
    }

    private void evaluate(ClaimedVerification claimed) {
        try {
            commands.push(new EvaluateVerificationCommand(claimed.id(), claimed.attempt()));
        } catch (RuntimeException e) {
            // The lease expires and the verification is claimed again.
            LoggerFactory.getLogger(VerificationSweep.class)
                    .warn("Verification {} could not be recorded", claimed.id(), e);
        } finally {
            running.remove(claimed.id(), claimed.attempt());
        }
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
