package dev.asf.agentexecution.core.application.observetoolserver;

import dev.asf.agentexecution.core.domain.model.ExternalTool;
import dev.asf.agentexecution.core.domain.model.ToolDefinitionContent;
import dev.asf.agentexecution.core.domain.port.ExternalTools;
import dev.asf.toolgateway.api.ToolServers;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ObserveToolServerCommandHandler extends DomainCommandHandler<ObserveToolServerCommand> {

    private static final int MAX_PROBLEM = 500;

    private final ExternalTools tools;
    private final ToolServers servers;
    private final Clock clock;

    public ObserveToolServerCommandHandler(ExternalTools tools, ToolServers servers, Clock clock) {
        this.tools = tools;
        this.servers = servers;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ObserveToolServerCommand command) {
        var server = servers.server(command.server()).orElse(null);
        if (server == null) {
            return DomainCommandResponse.failResponse("The server '%s' is not configured".formatted(command.server()));
        }
        if (command.problem() != null) {
            var problem = command.problem().replace("\0", "");
            tools.failed(server.name(), problem.substring(0, Math.min(problem.length(), MAX_PROBLEM)));
            return DomainCommandResponse.successResponse(null);
        }
        var unknown = command.tools().stream()
                .filter(tool -> !server.tools().contains(tool.name()))
                .findFirst();
        if (unknown.isPresent()) {
            return DomainCommandResponse.failResponse("The tool '%s' of the server '%s' is not configured"
                    .formatted(unknown.get().name(), server.name()));
        }
        var now = clock.instant();
        for (var seen : command.tools()) {
            var definition = ToolDefinitionContent.of(
                    seen.name(), seen.description(), seen.inputSchema(), seen.readOnlyHint());
            tools.inTool(server.name(), seen.name(), () -> {
                var found = tools.find(server.name(), seen.name());
                if (found.isEmpty()) {
                    tools.addDefinition(definition);
                    tools.save(ExternalTool.firstSeen(server.name(), seen.name(), definition.digest(), now));
                } else if (!found.get().seenDigest().equals(definition.digest())) {
                    tools.addDefinition(definition);
                    found.get().seen(definition.digest(), now);
                    tools.save(found.get());
                }
                return null;
            });
        }
        tools.reached(server.name(), now);
        return DomainCommandResponse.successResponse(null);
    }
}
