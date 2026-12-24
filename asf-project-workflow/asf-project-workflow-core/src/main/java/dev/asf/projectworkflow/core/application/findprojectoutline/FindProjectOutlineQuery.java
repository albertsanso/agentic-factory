package dev.asf.projectworkflow.core.application.findprojectoutline;

import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code ProjectOutline} of a project, also of the default one, or fails if there is none. */
public class FindProjectOutlineQuery extends DomainQuery {

    private final ProjectKey key;

    public FindProjectOutlineQuery(ProjectKey key) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
    }

    public ProjectKey key() {
        return key;
    }
}
