package dev.asf.workmanagement.core.application.finddeliveryfigures;

import dev.asf.workmanagement.core.DeliveryFigures;
import dev.asf.workmanagement.core.EndedChanges;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Reads the period and the one before it together. */
public class FindDeliveryFiguresQueryHandler extends DomainQueryHandler<FindDeliveryFiguresQuery, DeliveryFigures> {

    private final EndedChanges changes;

    public FindDeliveryFiguresQueryHandler(EndedChanges changes) {
        this.changes = changes;
    }

    @Override
    public DomainQueryResponse<DeliveryFigures> handle(FindDeliveryFiguresQuery query) {
        var period = query.period();
        var parts = changes.of(query.user(), query.projects(), period.before().from(), period.until()).stream()
                .collect(Collectors.partitioningBy(change -> period.contains(change.endedAt())));
        return DomainQueryResponse.sucessResponse(DeliveryFigures.of(parts.get(true), parts.get(false)));
    }
}
