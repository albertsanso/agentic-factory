package dev.asf.changedelivery.core.application.finddiagnosisbuild;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the {@code DiagnosisDetails} of a work item, or fails if it diagnoses nothing. */
public class FindDiagnosisBuildQuery extends DomainQuery {

    private final WorkItemId workItemId;

    public FindDiagnosisBuildQuery(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
