package dev.asf.governance.core.application.checkgateaccess;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers true if there is such a gate and {@code user} has access to the project of its work item. Whoever decides
 * for a person without the HTTP API asks this first: {@code ApproveGateCommand} does not.
 */
public class CheckGateAccessQuery extends DomainQuery {

    private final UUID gateId;
    private final String user;

    public CheckGateAccessQuery(UUID gateId, String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.gateId = gateId;
        this.user = user;
    }

    public UUID gateId() {
        return gateId;
    }

    public String user() {
        return user;
    }
}
