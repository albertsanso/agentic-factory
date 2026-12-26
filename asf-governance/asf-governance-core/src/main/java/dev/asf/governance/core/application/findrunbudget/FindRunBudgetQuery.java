package dev.asf.governance.core.application.findrunbudget;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a {@code RunBudgetView}, or fails if there is no such run. */
public class FindRunBudgetQuery extends DomainQuery {

    private final RunId runId;

    public FindRunBudgetQuery(RunId runId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
    }

    public RunId runId() {
        return runId;
    }
}
