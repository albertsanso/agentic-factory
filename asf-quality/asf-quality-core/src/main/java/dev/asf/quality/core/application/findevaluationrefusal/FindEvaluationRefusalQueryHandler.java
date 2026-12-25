package dev.asf.quality.core.application.findevaluationrefusal;

import dev.asf.quality.core.EvaluationRule;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindEvaluationRefusalQueryHandler
        extends DomainQueryHandler<FindEvaluationRefusalQuery, Optional<String>> {

    private final EvaluationRule rule;

    public FindEvaluationRefusalQueryHandler(EvaluationRule rule) {
        this.rule = rule;
    }

    @Override
    public DomainQueryResponse<Optional<String>> handle(FindEvaluationRefusalQuery query) {
        return DomainQueryResponse.sucessResponse(rule.refusal(query.role(), query.version()));
    }
}
