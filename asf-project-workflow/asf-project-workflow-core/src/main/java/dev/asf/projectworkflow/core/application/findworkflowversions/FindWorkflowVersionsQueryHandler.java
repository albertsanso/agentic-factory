package dev.asf.projectworkflow.core.application.findworkflowversions;

import dev.asf.projectworkflow.core.WorkflowVersionDetails;
import dev.asf.projectworkflow.core.WorkflowVersionReader;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkflowVersionsQueryHandler
        extends DomainQueryHandler<FindWorkflowVersionsQuery, List<WorkflowVersionDetails>> {

    private final WorkflowVersionReader reader;

    public FindWorkflowVersionsQueryHandler(WorkflowVersionReader reader) {
        this.reader = reader;
    }

    @Override
    public DomainQueryResponse<List<WorkflowVersionDetails>> handle(FindWorkflowVersionsQuery query) {
        return DomainQueryResponse.sucessResponse(reader.all());
    }
}
