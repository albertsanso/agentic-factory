package dev.asf.agentexecution.core.application.finishtoolcall;

import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.ToolCallRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Keeps the result only while its attempt runs, as only then the call can be repeated. */
public class FinishToolCallCommandHandler extends DomainCommandHandler<FinishToolCallCommand> {

    private final RunRepository runs;
    private final ToolCallRepository calls;

    public FinishToolCallCommandHandler(RunRepository runs, ToolCallRepository calls) {
        this.runs = runs;
        this.calls = calls;
    }

    @Override
    public DomainCommandResponse handle(FinishToolCallCommand command) {
        var known = calls.find(command.toolCallId()).filter(call -> call.runId().equals(command.runId()));
        if (known.isEmpty()) {
            return DomainCommandResponse.failResponse("Unknown tool call " + command.toolCallId());
        }
        calls.update(command.toolCallId(), call -> {
            if (!call.finish(command.outcome(), command.duration(), command.digest())) {
                return false;
            }
            var running = runs.find(call.runId()).filter(run -> run.isHeldBy(call.attempt()));
            if (running.isPresent() && command.result() != null) {
                calls.storeResult(call, command.result());
            }
            return true;
        });
        return DomainCommandResponse.successResponse(command.toolCallId());
    }
}
