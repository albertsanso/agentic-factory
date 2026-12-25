package dev.asf.controlplane;

import dev.asf.agentexecution.core.application.judgecanaries.JudgeCanariesCommand;
import dev.asf.agentexecution.core.application.markroundsused.MarkRoundsUsedCommand;
import dev.asf.agentexecution.core.domain.model.CanaryRules;
import dev.asf.platform.messaging.Subscription;
import dev.asf.workmanagement.api.WorkItemBlocked;
import java.time.Duration;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Ends canaries of agent versions that fail, at an interval: what they are judged by arrives in any order, so nothing
 * depends on an event that comes late or twice.
 */
@Configuration(proxyBeanMethods = false)
class CanarySweep {

    /** The limits of canaries that start from now on. Those that run keep theirs. */
    @Bean
    static CanaryRules canaryRules(
            @Value("${asf.canary.min-work-items}") int minWorkItems,
            @Value("${asf.canary.max-blocked}") int maxBlocked,
            @Value("${asf.canary.max-failed-runs}") int maxFailedRuns) {
        if (minWorkItems < 1) {
            throw new IllegalArgumentException("asf.canary.min-work-items must be at least 1: " + minWorkItems);
        }
        requirePercentage("asf.canary.max-blocked", maxBlocked);
        requirePercentage("asf.canary.max-failed-runs", maxFailedRuns);
        return new CanaryRules(minWorkItems, maxBlocked, maxFailedRuns);
    }

    private static void requirePercentage(String name, int value) {
        if (value < 0 || value > 100) {
            throw new IllegalArgumentException(name + " must be a percentage from 0 to 100: " + value);
        }
    }

    /** Events of older releases name no roles, nor does work that is blocked for another reason. */
    @Bean
    Subscription<WorkItemBlocked> recordUsedUpRounds(CommandBus commands) {
        return new Subscription<>(WorkItemBlocked.class, (_, event) -> {
            if (event.roundsUsedBy() == null) {
                return;
            }
            var response = commands.push(new MarkRoundsUsedCommand(event.workItemId(), event.roundsUsedBy()));
            if (!response.isSuccess()) {
                // So that the outbox repeats it.
                throw new IllegalStateException(String.valueOf(response.getResponse()));
            }
        });
    }

    @Bean
    Sweep judgeCanaries(CommandBus commands, @Value("${asf.canary.sweep-interval}") Duration interval) {
        if (!interval.isPositive()) {
            throw new IllegalArgumentException("asf.canary.sweep-interval must be above zero: " + interval);
        }
        return new Sweep(commands);
    }

    static class Sweep {

        private final CommandBus commands;

        Sweep(CommandBus commands) {
            this.commands = commands;
        }

        @Scheduled(fixedDelayString = "${asf.canary.sweep-interval}")
        void sweep() {
            commands.push(new JudgeCanariesCommand());
        }
    }
}
