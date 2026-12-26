package dev.asf.controlplane;

import dev.asf.agentexecution.core.application.deleteexpiredtranscripts.DeleteExpiredTranscriptsCommand;
import dev.asf.agentexecution.api.ReplayEnded;
import dev.asf.agentexecution.api.ReplayStopped;
import dev.asf.agentexecution.api.TrialEnded;
import dev.asf.agentexecution.core.application.recordworkitemend.RecordWorkItemEndCommand;
import dev.asf.platform.messaging.Subscription;
import dev.asf.quality.api.EvaluationEnded;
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

    /** A trial has no work item to end: its clock starts when its run does. */
    @Bean
    Subscription<TrialEnded> recordTrialEnd(CommandBus commands) {
        return new Subscription<>(TrialEnded.class, (_, event) -> end(commands, event.trialId()));
    }

    /** Nor has a proposal for the scope of an iteration. */
    @Bean
    Subscription<dev.asf.agentexecution.api.ProposalEnded> recordProposalEnd(CommandBus commands) {
        return new Subscription<>(
                dev.asf.agentexecution.api.ProposalEnded.class, (_, event) -> end(commands, event.proposalId()));
    }

    /** Nor has a replay, which its own end or a person's stop ends. */
    @Bean
    Subscription<ReplayEnded> recordReplayEnd(CommandBus commands) {
        return new Subscription<>(ReplayEnded.class, (_, event) -> end(commands, standIn(event.runId())));
    }

    @Bean
    Subscription<ReplayStopped> recordReplayStop(CommandBus commands) {
        return new Subscription<>(ReplayStopped.class, (_, event) -> end(commands, standIn(event.runId())));
    }

    private static dev.asf.platform.kernel.WorkItemId standIn(dev.asf.platform.kernel.RunId replay) {
        return new dev.asf.platform.kernel.WorkItemId(replay.value());
    }

    /** Runs that a stop cancelled publish nothing, so their clock starts when their evaluation ends. */
    @Bean
    Subscription<EvaluationEnded> recordEvaluationEnd(CommandBus commands) {
        return new Subscription<>(EvaluationEnded.class, (_, event) -> event.runs()
                .forEach(run -> end(commands, new dev.asf.platform.kernel.WorkItemId(run))));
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
