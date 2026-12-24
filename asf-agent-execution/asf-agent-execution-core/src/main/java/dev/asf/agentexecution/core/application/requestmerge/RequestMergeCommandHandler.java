package dev.asf.agentexecution.core.application.requestmerge;

import dev.asf.agentexecution.core.domain.model.TaskMerge;
import dev.asf.agentexecution.core.domain.port.TaskMergeRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RequestMergeCommandHandler extends DomainCommandHandler<RequestMergeCommand> {

    private final TaskMergeRepository merges;
    private final Clock clock;

    public RequestMergeCommandHandler(TaskMergeRepository merges, Clock clock) {
        this.merges = merges;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RequestMergeCommand command) {
        merges.insertIfAbsent(TaskMerge.createNew(
                command.mergeId(),
                command.workItemId(),
                command.stage(),
                command.task(),
                command.runId(),
                command.repository(),
                clock.instant()));
        return DomainCommandResponse.successResponse(command.mergeId());
    }
}
