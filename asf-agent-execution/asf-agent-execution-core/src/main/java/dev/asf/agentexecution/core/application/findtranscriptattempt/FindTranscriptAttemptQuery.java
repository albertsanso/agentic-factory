package dev.asf.agentexecution.core.application.findtranscriptattempt;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the {@code Transcript.Entry}s of one attempt, in the order of the conversation, without those past their
 * retention. Whoever reads them records the read.
 */
public class FindTranscriptAttemptQuery extends DomainQuery {

    private final RunId runId;
    private final int attempt;

    public FindTranscriptAttemptQuery(RunId runId, int attempt) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
        this.attempt = attempt;
    }

    public RunId runId() {
        return runId;
    }

    public int attempt() {
        return attempt;
    }
}
