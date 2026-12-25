package dev.asf.agentexecution.core.application.cancelruns;

import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.domain.model.AttemptOutcome;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.TaskMerge;
import dev.asf.agentexecution.core.domain.port.TaskMergeRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.RunTimeline;
import dev.asf.agentexecution.core.domain.port.ToolCallRepository;
import dev.asf.execution.api.SandboxId;
import java.time.Clock;
import java.util.ArrayList;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class CancelRunsCommandHandler extends DomainCommandHandler<CancelRunsCommand> {

    private final RunRepository repository;
    private final SandboxCleaner cleaner;

    private final ToolCallRepository toolCalls;
    private final TaskMergeRepository merges;
    private final RunTimeline timeline;
    private final Clock clock;

    public CancelRunsCommandHandler(
            RunRepository repository,
            ToolCallRepository toolCalls,
            SandboxCleaner cleaner,
            TaskMergeRepository merges) {
        this(repository, toolCalls, cleaner, merges, RunTimeline.NONE, Clock.systemUTC());
    }

    public CancelRunsCommandHandler(
            RunRepository repository,
            ToolCallRepository toolCalls,
            SandboxCleaner cleaner,
            TaskMergeRepository merges,
            RunTimeline timeline,
            Clock clock) {
        this.toolCalls = toolCalls;
        this.merges = merges;
        this.timeline = timeline;
        this.clock = clock;
        this.repository = repository;
        this.cleaner = cleaner;
    }

    @Override
    public DomainCommandResponse handle(CancelRunsCommand command) {
        // The sandbox of a merge that is being done is removed by whoever does it, or else by the sweep of removals.
        merges.updatePending(command.workItemId(), TaskMerge::withdraw);
        var cancelled = new ArrayList<Run>();
        repository.updateUnfinished(command.workItemId(), run -> {
            if (run.cancel(clock.instant())) {
                cancelled.add(run);
            }
        });
        var now = clock.instant();
        // A cancelled run that was claimed had an attempt that was still running.
        cancelled.forEach(run -> {
            if (run.attempt() > 0) {
                toolCalls.deleteResults(run.id(), run.attempt());
                timeline.attemptEnded(run, run.attempt(), run.claimedAt(), now, AttemptOutcome.CANCELLED);
            }
            timeline.runEnded(run, now);
        });
        // After the transaction: removing a sandbox must not hold the locks.
        cancelled.stream()
                .filter(run -> run.attempt() > 0)
                .forEach(run -> cleaner.destroy(new SandboxId(run.id(), run.attempt())));
        return DomainCommandResponse.successResponse(command.workItemId());
    }
}
