package dev.asf.agentexecution.core.application.findagentversion;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code VersionDetails} of a published version, and fails without one. */
public class FindAgentVersionQuery extends DomainQuery {

    private final String role;
    private final String version;

    public FindAgentVersionQuery(String role, String version) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
        this.version = version;
    }

    public String role() {
        return role;
    }

    public String version() {
        return version;
    }
}
