package dev.asf.agentexecution.core.application.findagentrole;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code RoleDetails} for a person, and fails for an unknown role. */
public class FindAgentRoleQuery extends DomainQuery {

    private final String role;
    private final String user;

    public FindAgentRoleQuery(String role, String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
        this.user = user;
    }

    public String role() {
        return role;
    }

    public String user() {
        return user;
    }
}
