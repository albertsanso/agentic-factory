package dev.asf.agentexecution.core.application.findagentcanaries;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** The canaries of a role, newest first. Empty if it had none, or if there is no such role. */
public class FindAgentCanariesQuery extends DomainQuery {

    private final String role;

    public FindAgentCanariesQuery(String role) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
    }

    public String role() {
        return role;
    }
}
