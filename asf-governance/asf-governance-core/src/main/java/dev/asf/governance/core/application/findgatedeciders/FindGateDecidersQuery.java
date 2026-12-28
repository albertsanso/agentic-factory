package dev.asf.governance.core.application.findgatedeciders;

import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with a {@code Map<String, SortedSet<String>>}: those of {@code users} who can decide the gate now, access to
 * the project included, with the roles for which they can. Empty if there is no such gate.
 */
public class FindGateDecidersQuery extends DomainQuery {

    private final UUID gateId;
    private final List<String> users;

    public FindGateDecidersQuery(UUID gateId, Collection<String> users) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.gateId = gateId;
        this.users = List.copyOf(users);
    }

    public UUID gateId() {
        return gateId;
    }

    public List<String> users() {
        return users;
    }
}
