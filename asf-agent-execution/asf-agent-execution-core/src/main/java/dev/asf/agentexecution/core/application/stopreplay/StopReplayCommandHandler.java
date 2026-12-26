package dev.asf.agentexecution.core.application.stopreplay;

import dev.asf.agentexecution.core.ReplayRejection;
import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.domain.model.AttemptOutcome;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunPurpose;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.RunTimeline;
import dev.asf.agentexecution.core.domain.port.ToolCallRepository;
import dev.asf.execution.api.SandboxId;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicReference;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * As cancelling the runs of a work item, for one replay. Stopping and recording that a person stopped it are one
 * transaction. Its worker learns from its next renewal of the lease, and gets no further model call.
 */
public class StopReplayCommandHandler extends DomainCommandHandler<StopReplayCommand> {

    private final RunRepository runs;
    private final ToolCallRepository toolCalls;
    private final SandboxCleaner cleaner;
    private final RunTimeline timeline;
    private final Clock clock;

    public StopReplayCommandHandler(
            RunRepository runs,
            ToolCallRepository toolCalls,
            SandboxCleaner cleaner,
            RunTimeline timeline,
            Clock clock) {
        this.runs = runs;
        this.toolCalls = toolCalls;
        this.cleaner = cleaner;
        this.timeline = timeline;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(StopReplayCommand command) {
        var found = runs.find(command.runId());
        if (found.isEmpty()) {
            return DomainCommandResponse.failResponse(new ReplayRejection.NotFound());
        }
        if (found.get().purpose() != RunPurpose.REPLAY) {
            return refused("Only a replay can be stopped");
        }
        var stopped = new AtomicReference<Run>();
        var now = clock.instant();
        runs.update(command.runId(), run -> {
            var done = run.stop(command.actor(), now);
            if (done) {
                stopped.set(run);
            }
            return done;
        });
        var run = stopped.get();
        if (run == null) {
            return refused("The replay has ended");
        }
        if (run.attempt() > 0) {
            toolCalls.deleteResults(run.id(), run.attempt());
            timeline.attemptEnded(run, run.attempt(), run.claimedAt(), now, AttemptOutcome.CANCELLED);
        }
        timeline.runEnded(run, now);
        if (run.attempt() > 0) {
            // After the transaction: removing a sandbox must not hold the lock.
            cleaner.destroy(new SandboxId(run.id(), run.attempt()));
        }
        return DomainCommandResponse.successResponse(command.runId());
    }

    private static DomainCommandResponse refused(String reason) {
        return DomainCommandResponse.failResponse(new ReplayRejection.Refused(reason));
    }
}
