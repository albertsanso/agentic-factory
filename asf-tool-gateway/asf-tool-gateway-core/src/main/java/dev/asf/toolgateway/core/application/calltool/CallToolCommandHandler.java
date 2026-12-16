package dev.asf.toolgateway.core.application.calltool;

import dev.asf.toolgateway.core.ToolGateway;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class CallToolCommandHandler extends DomainCommandHandler<CallToolCommand> {

    private final ToolGateway gateway;

    public CallToolCommandHandler(ToolGateway gateway) {
        this.gateway = gateway;
    }

    @Override
    public DomainCommandResponse handle(CallToolCommand command) {
        return DomainCommandResponse.successResponse(
                gateway.call(command.grant(), command.tool(), command.arguments(), command.callId()));
    }
}
