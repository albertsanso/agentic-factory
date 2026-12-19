package dev.asf.changedelivery.core.application.finddelivers;

import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindDeliversQueryHandler extends DomainQueryHandler<FindDeliversQuery, Boolean> {

    private final DeliveryTargets targets;

    public FindDeliversQueryHandler(DeliveryTargets targets) {
        this.targets = targets;
    }

    @Override
    public DomainQueryResponse<Boolean> handle(FindDeliversQuery query) {
        return DomainQueryResponse.sucessResponse(targets.find(query.repository()).isPresent());
    }
}
