package dev.asf.projectworkflow.core.application.findapproverroles;

import dev.asf.projectworkflow.core.ProjectAccessPolicy;
import java.util.Set;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindApproverRolesQueryHandler extends DomainQueryHandler<FindApproverRolesQuery, Set<String>> {

    private final ProjectAccessPolicy access;

    public FindApproverRolesQueryHandler(ProjectAccessPolicy access) {
        this.access = access;
    }

    @Override
    public DomainQueryResponse<Set<String>> handle(FindApproverRolesQuery query) {
        return DomainQueryResponse.sucessResponse(access.approverRolesOf(query.user(), query.project()));
    }
}
