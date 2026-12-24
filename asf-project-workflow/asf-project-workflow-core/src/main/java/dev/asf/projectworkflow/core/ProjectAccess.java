package dev.asf.projectworkflow.core;

import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import java.util.Set;

/** The projects that a person has access to: {@code every} one, or those with {@code keys}. */
public record ProjectAccess(boolean every, Set<ProjectKey> keys) {

    public static final ProjectAccess NONE = new ProjectAccess(false, Set.of());

    public ProjectAccess {
        keys = Set.copyOf(keys);
    }

    public boolean allows(ProjectKey key) {
        return every || keys.contains(key);
    }
}
