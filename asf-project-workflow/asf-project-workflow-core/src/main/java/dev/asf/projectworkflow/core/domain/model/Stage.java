package dev.asf.projectworkflow.core.domain.model;

/**
 * {@code rework} is null if the stage has nothing to return to when it finds defects, and {@code gate} if no
 * person decides after it.
 */
public record Stage(String id, String agentRole, Rework rework, Gate gate) {

    public Stage(String id, String agentRole) {
        this(id, agentRole, null, null);
    }

    public Stage(String id, String agentRole, Rework rework) {
        this(id, agentRole, rework, null);
    }
}
