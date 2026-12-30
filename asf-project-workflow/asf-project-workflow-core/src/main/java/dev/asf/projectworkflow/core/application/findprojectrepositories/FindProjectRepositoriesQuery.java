package dev.asf.projectworkflow.core.application.findprojectrepositories;

import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the names of the repositories of a project, none if there is no such project. */
public class FindProjectRepositoriesQuery extends DomainQuery {

    private final ProjectKey key;

    public FindProjectRepositoriesQuery(ProjectKey key) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
    }

    public ProjectKey key() {
        return key;
    }
}
