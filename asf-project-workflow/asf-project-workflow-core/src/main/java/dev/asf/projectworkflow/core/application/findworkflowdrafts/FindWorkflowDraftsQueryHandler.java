package dev.asf.projectworkflow.core.application.findworkflowdrafts;

import dev.asf.projectworkflow.core.domain.model.WorkflowDraft;
import dev.asf.projectworkflow.core.domain.port.WorkflowDraftRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkflowDraftsQueryHandler extends DomainQueryHandler<FindWorkflowDraftsQuery, List<WorkflowDraft>> {

    private final WorkflowDraftRepository drafts;

    public FindWorkflowDraftsQueryHandler(WorkflowDraftRepository drafts) {
        this.drafts = drafts;
    }

    @Override
    public DomainQueryResponse<List<WorkflowDraft>> handle(FindWorkflowDraftsQuery query) {
        return DomainQueryResponse.sucessResponse(drafts.all());
    }
}
