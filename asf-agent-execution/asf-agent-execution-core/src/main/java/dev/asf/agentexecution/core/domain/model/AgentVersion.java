package dev.asf.agentexecution.core.domain.model;

import java.util.List;

/**
 * One version of the agent of a role. It never changes once published; {@code contentHash} identifies the files
 * that define it. {@code callLimit} is the number of tool calls that one attempt of a run may make.
 */
public record AgentVersion(
        String role,
        AgentVersionNumber number,
        String model,
        String effort,
        String prompt,
        List<String> tools,
        int callLimit,
        List<AgentRule> rules,
        String contentHash) {

    public AgentVersion {
        tools = List.copyOf(tools);
        rules = List.copyOf(rules);
    }

    @Override
    public String toString() {
        return role + "@" + number;
    }
}
