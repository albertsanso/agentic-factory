package dev.asf.agentexecution.core.application.findcanarycomparison;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code CanaryComparison} of a canary of the role, and fails without one. */
public class FindCanaryComparisonQuery extends DomainQuery {

    private final String role;
    private final UUID canary;

    public FindCanaryComparisonQuery(String role, UUID canary) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
        this.canary = canary;
    }

    public String role() {
        return role;
    }

    public UUID canary() {
        return canary;
    }
}
