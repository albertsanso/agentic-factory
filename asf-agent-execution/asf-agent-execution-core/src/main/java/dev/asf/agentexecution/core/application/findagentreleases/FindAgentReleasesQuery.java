package dev.asf.agentexecution.core.application.findagentreleases;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** The releases of a role, newest first. Empty if there is no such role. */
public class FindAgentReleasesQuery extends DomainQuery {

    private final String role;

    public FindAgentReleasesQuery(String role) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
    }

    public String role() {
        return role;
    }
}
