package dev.asf.agentexecution.core.application.findtranscript;

import dev.asf.agentexecution.core.Transcript;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.agentexecution.core.domain.port.TranscriptRepository;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Leaves out content that is past its retention, whether or not it was deleted yet. */
public class FindTranscriptQueryHandler extends DomainQueryHandler<FindTranscriptQuery, Transcript> {

    private final RunRepository runs;
    private final TranscriptRepository transcripts;
    private final Clock clock;
    private final Duration retention;

    public FindTranscriptQueryHandler(
            RunRepository runs, TranscriptRepository transcripts, Clock clock, Duration retention) {
        this.runs = runs;
        this.transcripts = transcripts;
        this.clock = clock;
        this.retention = retention;
    }

    @Override
    public DomainQueryResponse<Transcript> handle(FindTranscriptQuery query) {
        if (runs.find(query.runId()).isEmpty()) {
            return DomainQueryResponse.failResponse(null);
        }
        return DomainQueryResponse.sucessResponse(
                transcripts.transcript(query.runId(), clock.instant().minus(retention)));
    }
}
