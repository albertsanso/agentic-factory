package dev.asf.agentexecution.core.application.approveexternaltool;

import dev.asf.agentexecution.core.ExternalToolRejection;
import dev.asf.agentexecution.core.ExternalToolRejection.Kind;
import dev.asf.agentexecution.core.domain.model.ToolDefinitionContent;
import dev.asf.agentexecution.core.domain.port.ExternalTools;
import dev.asf.agentexecution.core.domain.port.ToolApprovers;
import dev.asf.toolgateway.api.ExternalToolName;
import dev.asf.toolgateway.api.ToolServers;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ApproveExternalToolCommandHandler extends DomainCommandHandler<ApproveExternalToolCommand> {

    private static final int MAX_DESCRIPTION = 4_000;
    private static final int MAX_DEFINITION_BYTES = 32 * 1024;

    private final ExternalTools tools;
    private final ToolServers servers;
    private final ToolApprovers approvers;
    private final Clock clock;

    public ApproveExternalToolCommandHandler(
            ExternalTools tools, ToolServers servers, ToolApprovers approvers, Clock clock) {
        this.tools = tools;
        this.servers = servers;
        this.approvers = approvers;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ApproveExternalToolCommand command) {
        if (!approvers.isToolApprover(command.actor())) {
            return refuse(Kind.NOT_ALLOWED, "Only a person with the approver role 'security' can approve a tool");
        }
        if (command.reason() == null || command.reason().isBlank()) {
            return refuse(Kind.INCOMPLETE, "An approval needs a reason");
        }
        if (command.digest() == null || command.digest().isBlank()) {
            return refuse(Kind.INCOMPLETE, "An approval names the digest of the definition that was read");
        }
        if (!command.readOnly()) {
            return refuse(Kind.INCOMPLETE, "Confirm with 'readOnly' that the tool only reads");
        }
        if (servers.serverOf(command.tool()).isEmpty()) {
            return refuse(Kind.UNKNOWN_TOOL, "There is no configured tool '%s'".formatted(command.tool()));
        }
        var name = ExternalToolName.parse(command.tool());
        return tools.inTool(name.server(), name.tool(), () -> {
            var tool = tools.find(name.server(), name.tool()).orElse(null);
            if (tool == null) {
                return refuse(Kind.UNKNOWN_TOOL, "The server has not listed '%s' yet".formatted(command.tool()));
            }
            if (!tool.seenDigest().equals(command.digest())) {
                return refuse(Kind.REFUSED, ("The definition changed since you read it: the server now gives %s."
                        + " Read it and approve that one.").formatted(tool.seenDigest()));
            }
            var definition = tools.definition(tool.seenDigest())
                    .orElseThrow(() -> new IllegalStateException("No definition " + tool.seenDigest()));
            var problem = problem(definition);
            if (problem.isPresent()) {
                return refuse(Kind.REFUSED, problem.get());
            }
            tool.approve(command.digest(), command.actor(), command.reason(), clock.instant());
            tools.save(tool);
            return DomainCommandResponse.successResponse(null);
        });
    }

    private static Optional<String> problem(ToolDefinitionContent definition) {
        if (Boolean.FALSE.equals(definition.readOnlyHint())) {
            return Optional.of("The server says that the tool changes something, and only tools that read are offered");
        }
        if (definition.description().length() > MAX_DESCRIPTION) {
            return Optional.of("The description has %d characters, and at most %d are allowed"
                    .formatted(definition.description().length(), MAX_DESCRIPTION));
        }
        if (definition.content().length > MAX_DEFINITION_BYTES) {
            return Optional.of("The definition has %d bytes, and at most %d are allowed"
                    .formatted(definition.content().length, MAX_DEFINITION_BYTES));
        }
        if (!"object".equals(definition.inputSchema().get("type"))) {
            return Optional.of("The schema of the arguments is not that of an object");
        }
        if (refersOutside(definition.inputSchema())) {
            return Optional.of("The schema refers to something outside itself");
        }
        return Optional.empty();
    }

    private static boolean refersOutside(Object schema) {
        return switch (schema) {
            case Map<?, ?> map -> map.entrySet().stream().anyMatch(entry ->
                    ("$ref".equals(entry.getKey()) || "$dynamicRef".equals(entry.getKey())
                                    || "$recursiveRef".equals(entry.getKey()))
                                    && entry.getValue() instanceof String target && !target.startsWith("#")
                            || refersOutside(entry.getValue()));
            case List<?> list -> list.stream().anyMatch(ApproveExternalToolCommandHandler::refersOutside);
            case null, default -> false;
        };
    }

    private static DomainCommandResponse refuse(Kind kind, String message) {
        return DomainCommandResponse.failResponse(new ExternalToolRejection(kind, message));
    }
}
