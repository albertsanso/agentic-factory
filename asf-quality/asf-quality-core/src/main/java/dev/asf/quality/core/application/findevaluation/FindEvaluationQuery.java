package dev.asf.quality.core.application.findevaluation;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** The report of one evaluation; fails if there is none. */
public class FindEvaluationQuery extends DomainQuery {

    private final UUID evaluationId;

    public FindEvaluationQuery(UUID evaluationId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.evaluationId = evaluationId;
    }

    public UUID evaluationId() {
        return evaluationId;
    }
}
