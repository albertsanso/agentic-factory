package dev.asf.governance.core.application.findworkitemofgate;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code WorkItemId} that a gate belongs to, or fails if there is no such gate. */
public class FindWorkItemOfGateQuery extends DomainQuery {

    private final UUID gateId;

    public FindWorkItemOfGateQuery(UUID gateId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.gateId = gateId;
    }

    public UUID gateId() {
        return gateId;
    }
}
