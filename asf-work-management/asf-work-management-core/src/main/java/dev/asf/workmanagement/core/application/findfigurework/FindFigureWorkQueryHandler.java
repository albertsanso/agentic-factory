package dev.asf.workmanagement.core.application.findfigurework;

import dev.asf.workmanagement.core.DeliveryFigures;
import dev.asf.workmanagement.core.DeliveryFigures.Contribution;
import dev.asf.workmanagement.core.EndedChanges;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindFigureWorkQueryHandler extends DomainQueryHandler<FindFigureWorkQuery, List<Contribution>> {

    private final EndedChanges changes;

    public FindFigureWorkQueryHandler(EndedChanges changes) {
        this.changes = changes;
    }

    @Override
    public DomainQueryResponse<List<Contribution>> handle(FindFigureWorkQuery query) {
        var period = query.period();
        return DomainQueryResponse.sucessResponse(DeliveryFigures.behind(
                query.figure(), changes.of(query.user(), query.projects(), period.from(), period.until())));
    }
}
