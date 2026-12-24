package dev.asf.projectworkflow.core.domain.model;

/**
 * {@code rework} is null if the stage has nothing to return to when it finds defects, {@code gate} if no
 * person decides after it, {@code exit} if it has no criteria to meet, and {@code tasks} if one agent does all of it.
 */
public record Stage(String id, String agentRole, Rework rework, Gate gate, Exit exit, Tasks tasks) {

    public Stage(String id, String agentRole, Rework rework, Gate gate, Exit exit) {
        this(id, agentRole, rework, gate, exit, null);
    }

    public Stage(String id, String agentRole, Rework rework, Gate gate) {
        this(id, agentRole, rework, gate, null);
    }

    public Stage(String id, String agentRole) {
        this(id, agentRole, null, null);
    }

    public Stage(String id, String agentRole, Rework rework) {
        this(id, agentRole, rework, null);
    }
}
