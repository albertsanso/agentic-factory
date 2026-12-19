package dev.asf.controlplane;

import dev.asf.agentexecution.core.application.sweeptoolcalls.SweepToolCallsCommand;
import java.time.Duration;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Tidies, at an interval, the tool calls of attempts that ended without that step. */
@Component
class ToolCallSweep {

    private final CommandBus commands;

    ToolCallSweep(CommandBus commands, @Value("${asf.tool-calls.sweep-interval}") Duration interval) {
        if (!interval.isPositive()) {
            throw new IllegalArgumentException("asf.tool-calls.sweep-interval must be above zero: " + interval);
        }
        this.commands = commands;
    }

    @Scheduled(fixedDelayString = "${asf.tool-calls.sweep-interval}")
    void sweep() {
        commands.push(new SweepToolCallsCommand());
    }
}
