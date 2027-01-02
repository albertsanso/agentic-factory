package dev.asf.operations.core.application.findactionoutcome;

import java.time.ZonedDateTime;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ActionDetails} of an action that failed or whose outcome is unknown; fails otherwise. */
public class FindActionOutcomeQuery extends DomainQuery {

    private final UUID incidentId;
    private final Set<String> users;

    public FindActionOutcomeQuery(UUID incidentId, Set<String> users) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.incidentId = incidentId;
        this.users = Set.copyOf(users);
    }

    public UUID incidentId() {
        return incidentId;
    }

    public Set<String> users() {
        return users;
    }
}
