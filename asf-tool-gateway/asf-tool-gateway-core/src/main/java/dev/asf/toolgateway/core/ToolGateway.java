package dev.asf.toolgateway.core;

import dev.asf.agentexecution.api.RunGrant;
import dev.asf.toolgateway.core.domain.model.ToolDefinition;
import dev.asf.toolgateway.core.domain.model.ToolPolicy;
import dev.asf.toolgateway.core.domain.model.ToolResult;
import dev.asf.toolgateway.core.domain.port.Tool;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The only way for an agent to act. Every call is checked against the role of its run and logged. */
public class ToolGateway {

    private static final Logger log = LoggerFactory.getLogger(ToolGateway.class);

    private final Map<String, Tool> tools;
    private final ToolPolicy policy;

    public ToolGateway(List<Tool> tools, ToolPolicy policy) {
        this.tools = tools.stream().collect(Collectors.toMap(t -> t.definition().name(), Function.identity()));
        this.policy = policy;
        policy.toolsByRole().forEach((role, names) -> names.forEach(name -> {
            if (!this.tools.containsKey(name)) {
                throw new IllegalArgumentException("Role '%s' lists the unknown tool '%s'".formatted(role, name));
            }
        }));
    }

    public List<ToolDefinition> definitions() {
        return tools.values().stream().map(Tool::definition).toList();
    }

    public boolean allows(RunGrant grant, String tool) {
        return policy.allows(grant.agentRole(), tool);
    }

    public ToolResult call(RunGrant grant, String name, Map<String, Object> arguments) {
        if (!allows(grant, name)) {
            log.warn("Run {} attempt {}: {} denied for role {}", grant.runId(), grant.attempt(), name, grant.agentRole());
            return ToolResult.error("The tool '%s' is not available to you".formatted(name));
        }
        var start = System.nanoTime();
        var outcome = "broke";
        try {
            var result = tools.get(name).call(grant, arguments);
            outcome = result.error() ? "error" : "ok";
            return result;
        } finally {
            var millis = (System.nanoTime() - start) / 1_000_000;
            log.info("Run {} attempt {}: {} {} in {} ms", grant.runId(), grant.attempt(), name, outcome, millis);
        }
    }
}
