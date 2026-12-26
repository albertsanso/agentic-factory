package dev.asf.agentexecution.core.application.withdrawexternaltool;

import dev.asf.agentexecution.core.ExternalToolRejection;
import dev.asf.agentexecution.core.ExternalToolRejection.Kind;
import dev.asf.agentexecution.core.domain.port.ExternalTools;
import dev.asf.agentexecution.core.domain.port.Operators;
import dev.asf.agentexecution.core.domain.port.ToolApprovers;
import dev.asf.toolgateway.api.ExternalToolName;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Withdrawing is open to operators too: stopping a leak should not wait for one person. */
public class WithdrawExternalToolCommandHandler extends DomainCommandHandler<WithdrawExternalToolCommand> {

    private final ExternalTools tools;
    private final ToolApprovers approvers;
    private final Operators operators;
    private final Clock clock;

    public WithdrawExternalToolCommandHandler(
            ExternalTools tools, ToolApprovers approvers, Operators operators, Clock clock) {
        this.tools = tools;
        this.approvers = approvers;
        this.operators = operators;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(WithdrawExternalToolCommand command) {
        if (!operators.isOperator(command.actor()) && !approvers.isToolApprover(command.actor())) {
            return refuse(
                    Kind.NOT_ALLOWED, "Only an operator or a person with the approver role 'security' can withdraw");
        }
        if (command.reason() == null || command.reason().isBlank()) {
            return refuse(Kind.INCOMPLETE, "A withdrawal needs a reason");
        }
        var unknown = "There is no approval of a tool '%s'".formatted(command.tool());
        if (!ExternalToolName.isExternal(command.tool())) {
            return refuse(Kind.UNKNOWN_TOOL, unknown);
        }
        var at = command.tool().indexOf("__");
        var server = command.tool().substring(0, at);
        var name = command.tool().substring(at + 2);
        return tools.inTool(server, name, () -> {
            var tool = tools.find(server, name).orElse(null);
            if (tool == null || tool.approval() == null) {
                return refuse(Kind.UNKNOWN_TOOL, unknown);
            }
            // Withdrawing again changes nothing.
            if (tool.withdraw(command.actor(), command.reason(), clock.instant())) {
                tools.save(tool);
            }
            return DomainCommandResponse.successResponse(null);
        });
    }

    private static DomainCommandResponse refuse(Kind kind, String message) {
        return DomainCommandResponse.failResponse(new ExternalToolRejection(kind, message));
    }
}
