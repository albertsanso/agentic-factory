package dev.asf.projectworkflow.core.application.findprojectaccess;

import dev.asf.projectworkflow.core.ProjectAccess;
import dev.asf.projectworkflow.core.ProjectAccessPolicy;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindProjectAccessQueryHandler extends DomainQueryHandler<FindProjectAccessQuery, ProjectAccess> {

    private final ProjectAccessPolicy access;

    public FindProjectAccessQueryHandler(ProjectAccessPolicy access) {
        this.access = access;
    }

    @Override
    public DomainQueryResponse<ProjectAccess> handle(FindProjectAccessQuery query) {
        return DomainQueryResponse.sucessResponse(access.accessOf(query.user()));
    }
}
