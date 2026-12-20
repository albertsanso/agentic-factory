package dev.asf.agentexecution.core.application.recordtranscriptread;

import dev.asf.agentexecution.core.domain.port.RunRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RecordTranscriptReadCommandHandler extends DomainCommandHandler<RecordTranscriptReadCommand> {

    private final RunRepository runs;

    public RecordTranscriptReadCommandHandler(RunRepository runs) {
        this.runs = runs;
    }

    @Override
    public DomainCommandResponse handle(RecordTranscriptReadCommand command) {
        return runs.update(command.runId(), run -> run.transcriptRead(command.actor()))
                ? DomainCommandResponse.successResponse(command.runId())
                : DomainCommandResponse.failResponse("There is no such run");
    }
}
