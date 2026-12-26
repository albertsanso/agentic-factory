package dev.asf.toolgateway.core.application.findexternaldefinition;

import dev.asf.toolgateway.core.ExternalToolWatch;
import dev.asf.toolgateway.core.domain.model.ToolDefinition;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindExternalDefinitionQueryHandler
        extends DomainQueryHandler<FindExternalDefinitionQuery, ToolDefinition> {

    private final ExternalToolWatch watch;

    public FindExternalDefinitionQueryHandler(ExternalToolWatch watch) {
        this.watch = watch;
    }

    @Override
    public DomainQueryResponse<ToolDefinition> handle(FindExternalDefinitionQuery query) {
        return watch.definition(query.tool(), query.digest())
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
