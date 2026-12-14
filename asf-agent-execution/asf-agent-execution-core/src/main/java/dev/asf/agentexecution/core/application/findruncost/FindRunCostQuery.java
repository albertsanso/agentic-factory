package dev.asf.agentexecution.core.application.findruncost;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a {@code RunCostReport}, or fails if there is no such run. */
public class FindRunCostQuery extends DomainQuery {

    private final RunId runId;

    public FindRunCostQuery(RunId runId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
    }

    public RunId runId() {
        return runId;
    }
}
