package dev.asf.governance.core.application.findgate;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with {@code GateDetails}, or fails if there is no such gate. */
public class FindGateQuery extends DomainQuery {

    private final UUID gateId;

    public FindGateQuery(UUID gateId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.gateId = gateId;
    }

    public UUID gateId() {
        return gateId;
    }
}
