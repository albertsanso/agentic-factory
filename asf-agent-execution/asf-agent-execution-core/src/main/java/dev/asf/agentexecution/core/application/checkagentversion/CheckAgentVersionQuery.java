package dev.asf.agentexecution.core.application.checkagentversion;

import dev.asf.agentexecution.core.VersionChanges;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code VersionPreview} of what would be published, and fails without the version {@code base}. */
public class CheckAgentVersionQuery extends DomainQuery {

    private final String role;
    private final String base;
    private final VersionChanges changes;

    public CheckAgentVersionQuery(String role, String base, VersionChanges changes) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
        this.base = base;
        this.changes = changes;
    }

    public String role() {
        return role;
    }

    public String base() {
        return base;
    }

    public VersionChanges changes() {
        return changes;
    }
}
