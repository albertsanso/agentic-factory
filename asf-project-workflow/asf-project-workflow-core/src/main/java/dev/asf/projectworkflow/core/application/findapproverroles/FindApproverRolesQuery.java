package dev.asf.projectworkflow.core.application.findapproverroles;

import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the approver roles that count for a user in a project. */
public class FindApproverRolesQuery extends DomainQuery {

    private final String user;
    private final ProjectKey project;

    public FindApproverRolesQuery(String user, ProjectKey project) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.user = user;
        this.project = project;
    }

    public String user() {
        return user;
    }

    public ProjectKey project() {
        return project;
    }
}
