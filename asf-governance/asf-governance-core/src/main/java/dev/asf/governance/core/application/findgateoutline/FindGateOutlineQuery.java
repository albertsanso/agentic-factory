package dev.asf.governance.core.application.findgateoutline;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code GateOutline} of a gate, or fails if there is no such gate. */
public class FindGateOutlineQuery extends DomainQuery {

    private final UUID gateId;

    public FindGateOutlineQuery(UUID gateId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.gateId = gateId;
    }

    public UUID gateId() {
        return gateId;
    }
}
