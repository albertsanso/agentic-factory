package dev.asf.controlplane;

import dev.asf.agentexecution.core.application.removesandboxes.RemoveSandboxesCommand;
import java.time.Duration;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Removes, at an interval, the sandboxes that no claim needs and whose removal is due: those that could not be
 * removed when their claim ended, and those of a control plane that stopped before it tried.
 *
 * <p>At a fixed rate rather than with a fixed delay, like {@link ExhaustedRunSweep}: a removal that hangs must not
 * stop the delivery of events, which shares the one thread of the tasks with a fixed delay. Sweeps may overlap,
 * which is safe because each takes different rows.
 */
@Component
class SandboxRemovalSweep {

    private final CommandBus commands;

    SandboxRemovalSweep(CommandBus commands, @Value("${asf.sandbox-removals.sweep-interval}") Duration interval) {
        if (!interval.isPositive()) {
            throw new IllegalArgumentException("asf.sandbox-removals.sweep-interval must be above zero: " + interval);
        }
        this.commands = commands;
    }

    @Scheduled(fixedRateString = "${asf.sandbox-removals.sweep-interval}")
    void sweep() {
        commands.push(new RemoveSandboxesCommand());
    }
}
