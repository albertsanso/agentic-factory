package dev.asf.workmanagement.core.application.finddeliveryfigures;

import java.util.List;
import dev.asf.workmanagement.core.DeliveryFigures;
import dev.asf.workmanagement.core.EndedChanges;
import dev.asf.governance.api.WorkHistory.EndedWork;
import dev.asf.workmanagement.core.domain.port.ProductionRepository;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Reads the period and the one before it together. */
public class FindDeliveryFiguresQueryHandler extends DomainQueryHandler<FindDeliveryFiguresQuery, DeliveryFigures> {

    private final EndedChanges changes;

    private final ProductionRepository production;

    public FindDeliveryFiguresQueryHandler(EndedChanges changes, ProductionRepository production) {
        this.changes = changes;
        this.production = production;
    }

    @Override
    public DomainQueryResponse<DeliveryFigures> handle(FindDeliveryFiguresQuery query) {
        var period = query.period();
        var found = changes.of(
                query.user(), query.projects(), period.before().from(), period.until(),
                ends(production.deployed(period.before().from(), period.until())));
        var parts = found.ended().stream()
                .collect(Collectors.partitioningBy(change -> period.contains(change.endedAt())));
        var deployed = found.produced().stream()
                .collect(Collectors.partitioningBy(change -> period.contains(change.endedAt())));
        return DomainQueryResponse.sucessResponse(DeliveryFigures.of(
                parts.get(true), parts.get(false), deployed.get(true), deployed.get(false)));
    }

    private static List<EndedWork> ends(List<ProductionRepository.Produced> produced) {
        return produced.stream()
                .map(one -> new EndedWork(one.workItemId(), one.deployedAt(), true))
                .toList();
    }
}
