package dev.asf.quality.core.application.findendtoendsupport;

import dev.asf.quality.core.domain.port.EndToEndRules;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindEndToEndSupportQueryHandler extends DomainQueryHandler<FindEndToEndSupportQuery, Boolean> {

    private final EndToEndRules rules;

    public FindEndToEndSupportQueryHandler(EndToEndRules rules) {
        this.rules = rules;
    }

    @Override
    public DomainQueryResponse<Boolean> handle(FindEndToEndSupportQuery query) {
        return DomainQueryResponse.sucessResponse(rules.of(query.repository()).isPresent());
    }
}
