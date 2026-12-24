package dev.asf.projectworkflow.core.application.findmaysubmit;

import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Whether {@code user} may submit intents to the project {@code project}. Answers with a {@code Boolean}. */
public class FindMaySubmitQuery extends DomainQuery {

    private final String user;
    private final ProjectKey project;

    public FindMaySubmitQuery(String user, ProjectKey project) {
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
