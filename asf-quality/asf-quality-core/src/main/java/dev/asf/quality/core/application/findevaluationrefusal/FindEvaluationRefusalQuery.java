package dev.asf.quality.core.application.findevaluationrefusal;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with why a version cannot be evaluated, as an {@code Optional}. */
public class FindEvaluationRefusalQuery extends DomainQuery {

    private final String role;
    private final String version;

    public FindEvaluationRefusalQuery(String role, String version) {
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
