package dev.asf.quality.core.application.findcoveragesupport;

import dev.asf.quality.core.domain.port.CoverageRules;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindCoverageSupportQueryHandler extends DomainQueryHandler<FindCoverageSupportQuery, Boolean> {

    private final CoverageRules rules;

    public FindCoverageSupportQueryHandler(CoverageRules rules) {
        this.rules = rules;
    }

    @Override
    public DomainQueryResponse<Boolean> handle(FindCoverageSupportQuery query) {
        return DomainQueryResponse.sucessResponse(rules.of(query.repository()).isPresent());
    }
}
