package dev.asf.agentexecution.core.domain.model;

import java.util.List;

/**
 * One version of the agent of a role. It never changes once published; {@code contentHash} identifies the files
 * that define it. {@code callLimit} is the number of tool calls that one attempt of a run may make. {@code produces} is the
 * type that its report follows. {@code changes} says whether what it does in its sandbox is collected.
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
        String contentHash,
        ProducedType produces,
        ChangePolicy changes) {

    public AgentVersion {
        tools = List.copyOf(tools);
        rules = List.copyOf(rules);
        produces = produces == null ? ProducedType.DEFAULT : produces;
        changes = changes == null ? ChangePolicy.COLLECT : changes;
    }

    /** A version that names no produced type, whose changes are collected. */
    public AgentVersion(
            String role,
            AgentVersionNumber number,
            String model,
            String effort,
            String prompt,
            List<String> tools,
            int callLimit,
            List<AgentRule> rules,
            String contentHash) {
        this(role, number, model, effort, prompt, tools, callLimit, rules, contentHash, null, null);
    }

    @Override
    public String toString() {
        return role + "@" + number;
    }
}
