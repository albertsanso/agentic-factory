package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentRule;
import dev.asf.agentexecution.core.domain.model.ExternalTool;
import dev.asf.agentexecution.core.domain.port.ExternalTools;
import dev.asf.toolgateway.api.ExternalToolName;
import dev.asf.toolgateway.api.ToolServers;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The one place that says whether an external tool of an agent version is offered. */
public class ExternalToolOffers {

    private final ToolServers servers;
    private final ExternalTools tools;

    public ExternalToolOffers(ToolServers servers, ExternalTools tools) {
        this.servers = servers;
        this.tools = tools;
    }

    public ToolServers servers() {
        return servers;
    }

    /** What a configured tool is described as: as approved if it was, else as seen last; empty before that. */
    public String description(String name) {
        var parsed = ExternalToolName.parse(name);
        return tools.find(parsed.server(), parsed.tool())
                .flatMap(tool -> tools.definition(
                        tool.approval() == null ? tool.seenDigest() : tool.approval().digest()))
                .map(definition -> definition.description())
                .orElse("");
    }

    /** One offer for each external tool in the list, whatever repository a run works on. */
    public List<ExternalToolOffer> of(List<String> versionTools, List<AgentRule> rules) {
        return versionTools.stream()
                .filter(ExternalToolName::isExternal)
                .map(name -> offer(name, rules))
                .toList();
    }

    /** One offer for each external tool, for a run on {@code repository}, which is null for a run without one. */
    public List<ExternalToolOffer> ofRun(List<String> versionTools, List<AgentRule> rules, String repository) {
        return versionTools.stream()
                .filter(ExternalToolName::isExternal)
                .map(name -> servers.serverOf(name)
                        .filter(server -> !server.allows(repository))
                        .map(server -> withheld(name, repository == null
                                ? "A run without a repository gets no external tools"
                                : "The server '%s' is not configured for the repository '%s'"
                                        .formatted(server.name(), repository)))
                        .orElseGet(() -> offer(name, rules)))
                .toList();
    }

    private ExternalToolOffer offer(String name, List<AgentRule> rules) {
        if (servers.serverOf(name).isEmpty()) {
            return withheld(name, "It is not configured");
        }
        var parsed = ExternalToolName.parse(name);
        Optional<ExternalTool> found = tools.find(parsed.server(), parsed.tool());
        if (found.isEmpty()) {
            return withheld(name, "Its server has not listed it yet");
        }
        var tool = found.get();
        return switch (tool.state()) {
            case WAITING -> withheld(name, "It waits for approval");
            case CHANGED -> withheld(name, "Its description or schema changed and waits for approval");
            case WITHDRAWN -> withheld(name, "Its approval was withdrawn");
            case OFFERED -> withRules(name, tool.seenDigest(), rules);
        };
    }

    /** A rule on an argument that the approved schema lacks would never match, so the tool is withheld then. */
    private ExternalToolOffer withRules(String name, String digest, List<AgentRule> rules) {
        var properties = tools.definition(digest)
                .orElseThrow(() -> new IllegalStateException("No definition " + digest))
                .inputSchema()
                .get("properties");
        var arguments = properties instanceof Map<?, ?> map ? map.keySet() : java.util.Set.of();
        return rules.stream()
                .filter(rule -> rule.tool().equals(name) && !arguments.contains(rule.argument()))
                .findFirst()
                .map(rule -> withheld(name, "A rule of the agent version names the argument '%s', which it does not have"
                        .formatted(rule.argument())))
                .orElseGet(() -> new ExternalToolOffer(name, digest, null));
    }

    private static ExternalToolOffer withheld(String name, String reason) {
        return new ExternalToolOffer(name, null, reason);
    }
}
