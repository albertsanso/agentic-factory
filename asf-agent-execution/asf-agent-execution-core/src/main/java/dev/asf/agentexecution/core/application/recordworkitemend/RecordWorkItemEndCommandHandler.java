package dev.asf.agentexecution.core.application.recordworkitemend;

import dev.asf.agentexecution.core.domain.port.TranscriptRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** The time is when the event is handled, not when the work item ended; content lives a little longer, never shorter. */
public class RecordWorkItemEndCommandHandler extends DomainCommandHandler<RecordWorkItemEndCommand> {

    private final TranscriptRepository transcripts;
    private final Clock clock;

    public RecordWorkItemEndCommandHandler(TranscriptRepository transcripts, Clock clock) {
        this.transcripts = transcripts;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RecordWorkItemEndCommand command) {
        transcripts.markEnded(command.workItemId(), clock.instant());
        return DomainCommandResponse.successResponse(command.workItemId());
    }
}
