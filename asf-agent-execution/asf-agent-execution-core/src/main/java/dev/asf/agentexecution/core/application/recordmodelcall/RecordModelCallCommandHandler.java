package dev.asf.agentexecution.core.application.recordmodelcall;

import dev.asf.agentexecution.core.domain.model.ModelCall;
import dev.asf.agentexecution.core.domain.port.ModelCallRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Accepts usage whatever state the run is in: a call that was made has to be counted. */
public class RecordModelCallCommandHandler extends DomainCommandHandler<RecordModelCallCommand> {

    private final RunRepository runs;
    private final ModelCallRepository calls;

    public RecordModelCallCommandHandler(RunRepository runs, ModelCallRepository calls) {
        this.runs = runs;
        this.calls = calls;
    }

    @Override
    public DomainCommandResponse handle(RecordModelCallCommand command) {
        var run = runs.find(command.runId());
        if (run.isEmpty()) {
            return DomainCommandResponse.failResponse("Unknown run " + command.runId());
        }
        calls.insertIfAbsent(ModelCall.createNew(
                command.callId(), command.runId(), run.get().task(), command.answeredAt(), command.usages(), command.redactions()));
        return DomainCommandResponse.successResponse(command.callId());
    }
}
