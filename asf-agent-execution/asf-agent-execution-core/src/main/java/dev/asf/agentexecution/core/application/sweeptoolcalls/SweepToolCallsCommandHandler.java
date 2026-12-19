package dev.asf.agentexecution.core.application.sweeptoolcalls;

import dev.asf.agentexecution.core.domain.model.ToolCallOutcome;
import dev.asf.agentexecution.core.domain.port.ToolCallRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class SweepToolCallsCommandHandler extends DomainCommandHandler<SweepToolCallsCommand> {

    private final ToolCallRepository calls;

    public SweepToolCallsCommandHandler(ToolCallRepository calls) {
        this.calls = calls;
    }

    @Override
    public DomainCommandResponse handle(SweepToolCallsCommand command) {
        calls.updateUnfinishedOfEndedAttempts(call -> call.finish(ToolCallOutcome.UNKNOWN, null, null));
        calls.deleteResultsOfEndedAttempts();
        return DomainCommandResponse.successResponse(command.getClass().getSimpleName());
    }
}
