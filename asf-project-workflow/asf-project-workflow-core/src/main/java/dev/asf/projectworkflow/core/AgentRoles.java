package dev.asf.projectworkflow.core;

import java.util.Set;

/**
 * What the configured agents mean for a workflow. {@code keeping} are the roles whose changes are collected,
 * {@code specifying} those of which every version writes a specification and has its changes discarded, and
 * {@code planning} those of which every version writes a plan. {@code ambiguous} are the roles of which only some versions
 * write a specification, {@code diagnosing} those of which every version writes a diagnosis,
 * {@code investigating} those of which every version writes an incident report, and {@code sometimesPlanning} those of which only some write a plan: which version a work item
 * gets is decided later, so no workflow can rely on them.
 */
public record AgentRoles(
        Set<String> all,
        Set<String> keeping,
        Set<String> specifying,
        Set<String> ambiguous,
        Set<String> planning,
        Set<String> sometimesPlanning,
        Set<String> diagnosing,
        Set<String> investigating) {

    public AgentRoles {
        all = Set.copyOf(all);
        keeping = Set.copyOf(keeping);
        specifying = Set.copyOf(specifying);
        ambiguous = Set.copyOf(ambiguous);
        planning = Set.copyOf(planning);
        sometimesPlanning = Set.copyOf(sometimesPlanning);
        diagnosing = Set.copyOf(diagnosing);
        investigating = Set.copyOf(investigating);
    }

    /** Roles of which none writes a diagnosis or an incident report. */
    public AgentRoles(
            Set<String> all,
            Set<String> keeping,
            Set<String> specifying,
            Set<String> ambiguous,
            Set<String> planning,
            Set<String> sometimesPlanning) {
        this(all, keeping, specifying, ambiguous, planning, sometimesPlanning, Set.of(), Set.of());
    }

    /** Roles of which none writes a plan. */
    public AgentRoles(Set<String> all, Set<String> keeping, Set<String> specifying, Set<String> ambiguous) {
        this(all, keeping, specifying, ambiguous, Set.of(), Set.of());
    }

    /** Roles of which none writes a specification or a plan. */
    public AgentRoles(Set<String> all, Set<String> keeping) {
        this(all, keeping, Set.of(), Set.of());
    }
}
