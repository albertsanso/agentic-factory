package dev.asf.agentexecution.core.application.findstartingchange;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the starting changes of the attempt as an {@code Optional<RunChanges>}, which is empty if it starts
 * from the repository alone; fails unless {@code token} is the live token of this attempt of this run.
 */
public class FindStartingChangeQuery extends DomainQuery {

    private final String token;
    private final RunId runId;
    private final int attempt;

    public FindStartingChangeQuery(String token, RunId runId, int attempt) {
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
