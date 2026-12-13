package dev.asf.toolgateway.core.application.listtools;

import dev.asf.toolgateway.core.ToolGateway;
import dev.asf.toolgateway.core.domain.model.ToolDefinition;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class ListToolsQueryHandler extends DomainQueryHandler<ListToolsQuery, List<ToolDefinition>> {

    private final ToolGateway gateway;

    public ListToolsQueryHandler(ToolGateway gateway) {
        this.gateway = gateway;
    }

    @Override
    public DomainQueryResponse<List<ToolDefinition>> handle(ListToolsQuery query) {
        return DomainQueryResponse.sucessResponse(gateway.definitions());
    }
}
