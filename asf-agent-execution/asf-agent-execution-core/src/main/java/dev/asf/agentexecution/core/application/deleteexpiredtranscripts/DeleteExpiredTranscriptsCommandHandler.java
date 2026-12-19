package dev.asf.agentexecution.core.application.deleteexpiredtranscripts;

import dev.asf.agentexecution.core.domain.port.TranscriptRepository;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Deletes in batches until a batch is not full. Answers with the number of entries deleted. */
public class DeleteExpiredTranscriptsCommandHandler extends DomainCommandHandler<DeleteExpiredTranscriptsCommand> {

    static final int BATCH = 500;

    private final TranscriptRepository transcripts;
    private final Clock clock;
    private final Duration retention;

    public DeleteExpiredTranscriptsCommandHandler(TranscriptRepository transcripts, Clock clock, Duration retention) {
        this.transcripts = transcripts;
        this.clock = clock;
        this.retention = retention;
    }

    @Override
    public DomainCommandResponse handle(DeleteExpiredTranscriptsCommand command) {
        var cutoff = clock.instant().minus(retention);
        int total = 0;
        int deleted;
        do {
            deleted = transcripts.deleteEndedUntil(cutoff, BATCH);
            total += deleted;
        } while (deleted == BATCH);
        return DomainCommandResponse.successResponse(total);
    }
}
