package dev.asf.agentexecution.core.application.findstartingmerge;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with what is merged into the starting change of an attempt that resolves a conflict, or with nothing for another
 * one. Fails if the token is not the live one of this attempt of this run.
 */
public class FindStartingMergeQuery extends DomainQuery {

    private final String token;
    private final RunId runId;
    private final int attempt;

    public FindStartingMergeQuery(String token, RunId runId, int attempt) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.token = token;
        this.runId = runId;
        this.attempt = attempt;
    }

    public String token() {
        return token;
    }

    public RunId runId() {
        return runId;
    }

    public int attempt() {
        return attempt;
    }
}
