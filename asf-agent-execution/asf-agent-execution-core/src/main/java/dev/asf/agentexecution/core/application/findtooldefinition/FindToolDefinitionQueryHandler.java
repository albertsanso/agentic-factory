package dev.asf.agentexecution.core.application.findtooldefinition;

import dev.asf.agentexecution.core.domain.model.ToolDefinitionContent;
import dev.asf.agentexecution.core.domain.port.ExternalTools;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindToolDefinitionQueryHandler
        extends DomainQueryHandler<FindToolDefinitionQuery, ToolDefinitionContent> {

    private final ExternalTools tools;

    public FindToolDefinitionQueryHandler(ExternalTools tools) {
        this.tools = tools;
    }

    @Override
    public DomainQueryResponse<ToolDefinitionContent> handle(FindToolDefinitionQuery query) {
        return tools.definition(query.digest())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
