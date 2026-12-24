package dev.asf.workmanagement.core.application.findrunningiteration;

import dev.asf.workmanagement.core.IterationSummary;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRunningIterationQueryHandler extends DomainQueryHandler<FindRunningIterationQuery, IterationSummary> {

    private final IterationRepository iterations;

    public FindRunningIterationQueryHandler(IterationRepository iterations) {
        this.iterations = iterations;
    }

    @Override
    public DomainQueryResponse<IterationSummary> handle(FindRunningIterationQuery query) {
        return iterations
                .running(query.project())
                .map(IterationSummary::of)
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
