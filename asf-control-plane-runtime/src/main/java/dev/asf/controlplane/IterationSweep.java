package dev.asf.controlplane;

import dev.asf.workmanagement.core.application.endoverdueiterations.EndOverdueIterationsCommand;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.scheduling.annotation.Scheduled;

/** Moves active iterations whose time is over into review. No workflow waits for that moment. */
class IterationSweep {

    private final CommandBus commands;

    IterationSweep(CommandBus commands) {
        this.commands = commands;
    }

    @Scheduled(fixedDelayString = "${asf.iterations.sweep-interval}")
    void sweep() {
        commands.push(new EndOverdueIterationsCommand());
    }
}
