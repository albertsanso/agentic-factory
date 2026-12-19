package dev.asf.controlplane;

import dev.asf.agentexecution.core.application.deleteexpiredtranscripts.DeleteExpiredTranscriptsCommand;
import dev.asf.agentexecution.core.application.recordworkitemend.RecordWorkItemEndCommand;
import dev.asf.platform.messaging.Subscription;
import dev.asf.workmanagement.api.WorkItemCancelled;
import dev.asf.workmanagement.api.WorkItemDone;
import java.time.Duration;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Starts the clock of transcripts when a work item ends, and deletes the content that is past its retention, at an
 * interval. Reading leaves expired content out, so it does not matter when a pass runs.
 */
@Configuration(proxyBeanMethods = false)
class TranscriptSweep {

    @Bean
    static TranscriptRetention transcriptRetention(@Value("${asf.transcripts.retention}") Duration retention) {
        return new TranscriptRetention(retention);
    }

    @Bean
    Subscription<WorkItemDone> recordDone(CommandBus commands) {
        return new Subscription<>(WorkItemDone.class, (_, event) -> end(commands, event.workItemId()));
    }

    @Bean
    Subscription<WorkItemCancelled> recordCancelled(CommandBus commands) {
        return new Subscription<>(WorkItemCancelled.class, (_, event) -> end(commands, event.workItemId()));
    }

    private static void end(CommandBus commands, dev.asf.platform.kernel.WorkItemId workItemId) {
        var response = commands.push(new RecordWorkItemEndCommand(workItemId));
        if (!response.isSuccess()) {
            // So that the outbox repeats it.
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
    }

    @Bean
    Sweep deleteExpiredTranscripts(CommandBus commands, @Value("${asf.transcripts.sweep-interval}") Duration interval) {
        if (!interval.isPositive()) {
            throw new IllegalArgumentException("asf.transcripts.sweep-interval must be above zero: " + interval);
        }
        return new Sweep(commands);
    }

    static class Sweep {

        private final CommandBus commands;

        Sweep(CommandBus commands) {
            this.commands = commands;
        }

        @Scheduled(fixedDelayString = "${asf.transcripts.sweep-interval}")
        void sweep() {
            commands.push(new DeleteExpiredTranscriptsCommand());
        }
    }
}
