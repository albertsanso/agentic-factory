package dev.asf.agentexecution.core.domain.model;

import java.util.List;

/** Denies a call of {@code tool} whose {@code argument} matches one of the patterns in {@code deny}. */
public record AgentRule(String tool, String argument, List<String> deny) {

    public AgentRule {
        deny = List.copyOf(deny);
    }
}
