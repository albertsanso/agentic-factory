package dev.asf.projectworkflow.core.application.findmaysubmit;

import dev.asf.projectworkflow.core.ProjectAccessPolicy;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindMaySubmitQueryHandler extends DomainQueryHandler<FindMaySubmitQuery, Boolean> {

    private final ProjectAccessPolicy access;

    public FindMaySubmitQueryHandler(ProjectAccessPolicy access) {
        this.access = access;
    }

    @Override
    public DomainQueryResponse<Boolean> handle(FindMaySubmitQuery query) {
        return DomainQueryResponse.sucessResponse(access.maySubmit(query.user(), query.project()));
    }
}
