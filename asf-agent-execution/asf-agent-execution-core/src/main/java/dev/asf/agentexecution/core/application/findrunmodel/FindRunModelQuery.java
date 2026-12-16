package dev.asf.agentexecution.core.application.findrunmodel;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a {@code RunModel}, or fails if there is no such run. */
public class FindRunModelQuery extends DomainQuery {

    private final RunId runId;

    public FindRunModelQuery(RunId runId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
    }

    public RunId runId() {
        return runId;
    }
}
