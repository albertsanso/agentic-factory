package dev.asf.governance.core.application.findauditentries;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with a list of {@code AuditEntryDetails}, oldest first: those after {@code afterSeq} (all if null), of the
 * work item (of all if null), at most {@code limit} of them, and never more than {@link #MAX}.
 */
public class FindAuditEntriesQuery extends DomainQuery {

    public static final int MAX = 500;
    public static final int DEFAULT = 100;

    private final WorkItemId workItemId;
    private final Long afterSeq;
    private final int limit;

    public FindAuditEntriesQuery(WorkItemId workItemId, Long afterSeq, Integer limit) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.afterSeq = afterSeq;
        this.limit = limit == null ? DEFAULT : Math.max(1, Math.min(limit, MAX));
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public Long afterSeq() {
        return afterSeq;
    }

    public int limit() {
        return limit;
    }
}
