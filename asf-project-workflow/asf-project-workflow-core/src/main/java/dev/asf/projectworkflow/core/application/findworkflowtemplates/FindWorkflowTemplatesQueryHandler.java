package dev.asf.projectworkflow.core.application.findworkflowtemplates;

import dev.asf.projectworkflow.core.TemplateReader;
import dev.asf.projectworkflow.core.WorkflowTemplates;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkflowTemplatesQueryHandler
        extends DomainQueryHandler<FindWorkflowTemplatesQuery, WorkflowTemplates> {

    private final TemplateReader templates;

    public FindWorkflowTemplatesQueryHandler(TemplateReader templates) {
        this.templates = templates;
    }

    @Override
    public DomainQueryResponse<WorkflowTemplates> handle(FindWorkflowTemplatesQuery query) {
        return templates.read(query.riskClass())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
