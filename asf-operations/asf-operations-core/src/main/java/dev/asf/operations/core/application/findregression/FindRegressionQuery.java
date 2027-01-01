package dev.asf.operations.core.application.findregression;

import java.time.ZonedDateTime;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code RegressionDetails} of a check that found a regression. */
public class FindRegressionQuery extends DomainQuery {

    private final UUID checkId;
    private final Set<String> users;

    public FindRegressionQuery(UUID checkId, Set<String> users) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.checkId = checkId;
        this.users = Set.copyOf(users);
    }

    public UUID checkId() {
        return checkId;
    }

    public Set<String> users() {
        return users;
    }
}
