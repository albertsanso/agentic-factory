package dev.asf.agentexecution.core.application.findagentdecisions;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code AgentDecision}s that wait for this operator, the longest wait first. */
public class FindAgentDecisionsQuery extends DomainQuery {

    private final String user;

    public FindAgentDecisionsQuery(String user) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.user = user;
    }

    public String user() {
        return user;
    }
}
