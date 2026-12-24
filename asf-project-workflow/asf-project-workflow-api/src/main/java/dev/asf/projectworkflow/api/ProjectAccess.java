package dev.asf.projectworkflow.api;

import java.util.Set;

/** The projects that a person has access to: {@code every} one, or those with {@code keys}. */
public record ProjectAccess(boolean every, Set<String> keys) {

    /** That of somebody who works for the whole factory. */
    public static final ProjectAccess EVERY = new ProjectAccess(true, Set.of());

    public ProjectAccess {
        keys = Set.copyOf(keys);
    }

    public boolean allows(String project) {
        return every || keys.contains(project);
    }
}
