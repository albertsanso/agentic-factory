package dev.asf.agentexecution.core.application.requestreplay;

import dev.asf.agentexecution.core.ReplayRejection;
import dev.asf.agentexecution.core.Replayability;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.port.Replays;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.RunTraceReader;
import dev.asf.platform.kernel.WorkItemId;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * A replay copies the task and the agent version of the run that it repeats and is pinned to where that one started. Its
 * own ID stands for a work item, so that nothing of it reaches one, and it gets no pin.
 */
public class RequestReplayCommandHandler extends DomainCommandHandler<RequestReplayCommand> {

    private final RunRepository runs;
    private final RunTraceReader records;
    private final Replayability replayability;
    private final Replays replays;

    public RequestReplayCommandHandler(
            RunRepository runs, RunTraceReader records, Replayability replayability, Replays replays) {
        this.runs = runs;
        this.records = records;
        this.replayability = replayability;
        this.replays = replays;
    }

    @Override
    public DomainCommandResponse handle(RequestReplayCommand command) {
        var found = runs.find(command.repeated());
        if (found.isEmpty()) {
            return DomainCommandResponse.failResponse(new ReplayRejection.NotFound());
        }
        var run = found.get();
        return switch (replayability.of(run, records.read(run.id()).contextPacks())) {
            case Replayability.Answer.Refused(var reason) -> refused(reason);
            case Replayability.Answer.Possible(var start) -> replay(command, run, start);
        };
    }

    private DomainCommandResponse replay(RequestReplayCommand command, Run run, RunStart start) {
        var task = run.task();
        var replay = Run.createReplay(
                command.replayId(),
                new RunTask(
                        new WorkItemId(command.replayId().value()),
                        task.stage(),
                        task.agentRole(),
                        task.repository(),
                        task.instructions(),
                        task.planTask(),
                        start),
                run.agentVersion(),
                run.id(),
                command.actor());
        // Another request may have come first since the rule was asked.
        return replays.insert(replay)
                .map(other -> refused(Replayability.stillGoing(other.value().toString())))
                .orElseGet(() -> DomainCommandResponse.successResponse(command.replayId()));
    }

    private static DomainCommandResponse refused(String reason) {
        return DomainCommandResponse.failResponse(new ReplayRejection.Refused(reason));
    }
}
