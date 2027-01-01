package dev.asf.changedelivery.core.application.findnameschecks;

import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindNamesChecksQueryHandler extends DomainQueryHandler<FindNamesChecksQuery, Boolean> {

    private final DeliveryTargets targets;

    public FindNamesChecksQueryHandler(DeliveryTargets targets) {
        this.targets = targets;
    }

    @Override
    public DomainQueryResponse<Boolean> handle(FindNamesChecksQuery query) {
        return DomainQueryResponse.sucessResponse(targets.find(query.repository())
                .filter(target -> !target.checks().isEmpty())
                .isPresent());
    }
}
