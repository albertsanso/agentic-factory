package dev.asf.governance.core.application.findgate;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with {@code GateDetails}, or fails if there is no such gate. */
public class FindGateQuery extends DomainQuery {

    private final UUID gateId;
    private final String user;

    public FindGateQuery(UUID gateId, String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.gateId = gateId;
        this.user = user;
    }

    public UUID gateId() {
        return gateId;
    }

    /** Who asks: the details say whether they can decide. */
    public String user() {
        return user;
    }
}
