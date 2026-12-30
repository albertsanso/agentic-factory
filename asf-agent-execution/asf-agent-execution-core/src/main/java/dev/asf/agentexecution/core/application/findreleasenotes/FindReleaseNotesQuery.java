package dev.asf.agentexecution.core.application.findreleasenotes;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with an {@code Optional<ReleaseNotesDetails>}: what a run wrote under the ID of a draft. */
public class FindReleaseNotesQuery extends DomainQuery {

    private final WorkItemId draftId;

    public FindReleaseNotesQuery(WorkItemId draftId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.draftId = draftId;
    }

    public WorkItemId draftId() {
        return draftId;
    }
}
