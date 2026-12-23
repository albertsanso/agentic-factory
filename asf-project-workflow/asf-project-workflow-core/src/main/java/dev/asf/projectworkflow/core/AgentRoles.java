package dev.asf.projectworkflow.core;

import java.util.Set;

/**
 * What the configured agents mean for a workflow. {@code keeping} are the roles whose changes are collected, and
 * {@code specifying} those of which every version writes a specification and has its changes discarded.
 * {@code ambiguous} are the roles of which only some versions do so: which version a work item gets is decided
 * later, so no workflow can rely on them.
 */
public record AgentRoles(Set<String> all, Set<String> keeping, Set<String> specifying, Set<String> ambiguous) {

    public AgentRoles {
        all = Set.copyOf(all);
        keeping = Set.copyOf(keeping);
        specifying = Set.copyOf(specifying);
        ambiguous = Set.copyOf(ambiguous);
    }

    /** Roles of which none writes a specification. */
    public AgentRoles(Set<String> all, Set<String> keeping) {
        this(all, keeping, Set.of(), Set.of());
    }
}
