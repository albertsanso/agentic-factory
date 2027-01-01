package dev.asf.projectworkflow.core.application.findautomaticmergefit;

import dev.asf.projectworkflow.core.AgentRoles;
import dev.asf.projectworkflow.core.AutomaticMergeFit;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindAutomaticMergeFitQueryHandler
        extends DomainQueryHandler<FindAutomaticMergeFitQuery, List<String>> {

    private final WorkflowDefinitionRepository definitions;
    private final AgentRoles roles;

    public FindAutomaticMergeFitQueryHandler(WorkflowDefinitionRepository definitions, AgentRoles roles) {
        this.definitions = definitions;
        this.roles = roles;
    }

    @Override
    public DomainQueryResponse<List<String>> handle(FindAutomaticMergeFitQuery query) {
        return DomainQueryResponse.sucessResponse(definitions
                .find(query.ref())
                .map(workflow -> AutomaticMergeFit.lacking(workflow, query.tier(), roles))
                .orElseGet(() -> List.of("There is no workflow version %s".formatted(query.ref()))));
    }
}
