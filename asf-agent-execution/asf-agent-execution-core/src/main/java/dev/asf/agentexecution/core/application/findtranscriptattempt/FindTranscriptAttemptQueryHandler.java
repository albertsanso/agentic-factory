package dev.asf.agentexecution.core.application.findtranscriptattempt;

import dev.asf.agentexecution.core.Transcript;
import dev.asf.agentexecution.core.domain.port.TranscriptRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindTranscriptAttemptQueryHandler
        extends DomainQueryHandler<FindTranscriptAttemptQuery, List<Transcript.Entry>> {

    private final TranscriptRepository transcripts;
    private final Clock clock;
    private final Duration retention;

    public FindTranscriptAttemptQueryHandler(TranscriptRepository transcripts, Clock clock, Duration retention) {
        this.transcripts = transcripts;
        this.clock = clock;
        this.retention = retention;
    }

    @Override
    public DomainQueryResponse<List<Transcript.Entry>> handle(FindTranscriptAttemptQuery query) {
        return DomainQueryResponse.sucessResponse(
                transcripts.attempt(query.runId(), query.attempt(), clock.instant().minus(retention)));
    }
}
