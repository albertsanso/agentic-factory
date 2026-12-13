package dev.asf.toolgateway.core.application.mayusetool;

import dev.asf.toolgateway.core.ToolGateway;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class MayUseToolQueryHandler extends DomainQueryHandler<MayUseToolQuery, Boolean> {

    private final ToolGateway gateway;

    public MayUseToolQueryHandler(ToolGateway gateway) {
        this.gateway = gateway;
    }

    @Override
    public DomainQueryResponse<Boolean> handle(MayUseToolQuery query) {
        return DomainQueryResponse.sucessResponse(gateway.allows(query.grant(), query.tool()));
    }
}
