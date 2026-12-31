package dev.asf.workmanagement.core.application.findfigurework;

import dev.asf.workmanagement.core.DeliveryFigures;
import dev.asf.workmanagement.core.DeliveryFigures.Contribution;
import dev.asf.workmanagement.core.EndedChanges;
import dev.asf.governance.api.WorkHistory.EndedWork;
import dev.asf.workmanagement.core.domain.port.ProductionRepository;
import dev.asf.workmanagement.core.DeliveryFigure;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindFigureWorkQueryHandler extends DomainQueryHandler<FindFigureWorkQuery, List<Contribution>> {

    private final EndedChanges changes;

    private final ProductionRepository production;

    public FindFigureWorkQueryHandler(EndedChanges changes, ProductionRepository production) {
        this.changes = changes;
        this.production = production;
    }

    @Override
    public DomainQueryResponse<List<Contribution>> handle(FindFigureWorkQuery query) {
        var period = query.period();
        var counted = query.figure() == DeliveryFigure.TIME_TO_PRODUCTION
                ? changes.of(
                                query.user(), query.projects(), period.from(), period.until(),
                                ends(production.deployed(period.from(), period.until())))
                        .produced()
                : changes.of(query.user(), query.projects(), period.from(), period.until());
        return DomainQueryResponse.sucessResponse(DeliveryFigures.behind(query.figure(), counted));
    }

    private static List<EndedWork> ends(List<ProductionRepository.Produced> produced) {
        return produced.stream()
                .map(one -> new EndedWork(one.workItemId(), one.deployedAt(), true))
                .toList();
    }
}
