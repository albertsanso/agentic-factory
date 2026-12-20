package dev.asf.controlplane;

import dev.asf.agentexecution.core.application.failexhaustedruns.FailExhaustedRunsCommand;
import java.time.Duration;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Fails, at an interval, the runs that used up their attempts, and removes their sandboxes, whether or not a
 * worker asks for work.
 *
 * <p>At a fixed rate rather than with a fixed delay: Spring runs all tasks with a fixed delay on one thread, which
 * the outbox relay shares, and a removal that hangs must not stop the delivery of events. Sweeps may overlap,
 * which is safe because locked runs are skipped and a failed run is not found again.
 */
@Component
class ExhaustedRunSweep {

    private final CommandBus commands;

    ExhaustedRunSweep(CommandBus commands, @Value("${asf.exhausted-runs.sweep-interval}") Duration interval) {
        if (!interval.isPositive()) {
            throw new IllegalArgumentException("asf.exhausted-runs.sweep-interval must be above zero: " + interval);
        }
        this.commands = commands;
    }

    @Scheduled(fixedRateString = "${asf.exhausted-runs.sweep-interval}")
    void sweep() {
        commands.push(new FailExhaustedRunsCommand());
    }
}
