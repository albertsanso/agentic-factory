package dev.asf.projectworkflow.core.domain.model;

/** {@code rework} is null if the stage has nothing to return to when it finds defects. */
public record Stage(String id, String agentRole, Rework rework) {

    public Stage(String id, String agentRole) {
        this(id, agentRole, null);
    }
}
