package dev.asf.governance.core.application.decideautomaticmerge;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code MergeDecision} about the change {@code changeDigest} that the run {@code runId} delivered. It changes nothing. */
public class DecideAutomaticMergeQuery extends DomainQuery {

    private final WorkItemId workItemId;
    private final RunId runId;
    private final String changeDigest;

    public DecideAutomaticMergeQuery(WorkItemId workItemId, RunId runId, String changeDigest) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.runId = runId;
        this.changeDigest = changeDigest;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }

    public String changeDigest() {
        return changeDigest;
    }
}
