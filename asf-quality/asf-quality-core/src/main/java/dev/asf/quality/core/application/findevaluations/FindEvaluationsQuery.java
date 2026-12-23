package dev.asf.quality.core.application.findevaluations;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** The reports of the evaluations, newest first; of every role if {@code role} is null. */
public class FindEvaluationsQuery extends DomainQuery {

    private final String role;

    public FindEvaluationsQuery(String role) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
    }

    public String role() {
        return role;
    }
}
