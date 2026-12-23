package dev.asf.agentexecution.core.application.findspecifications;

import dev.asf.agentexecution.core.SpecificationDetails;
import dev.asf.agentexecution.core.Specifications;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindSpecificationsQueryHandler
        extends DomainQueryHandler<FindSpecificationsQuery, List<SpecificationDetails>> {

    private final Specifications specifications;

    public FindSpecificationsQueryHandler(Specifications specifications) {
        this.specifications = specifications;
    }

    @Override
    public DomainQueryResponse<List<SpecificationDetails>> handle(FindSpecificationsQuery query) {
        return DomainQueryResponse.sucessResponse(specifications.of(query.workItemId()));
    }
}
