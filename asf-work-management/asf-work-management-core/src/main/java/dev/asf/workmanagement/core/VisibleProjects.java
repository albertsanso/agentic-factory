package dev.asf.workmanagement.core;

import dev.asf.projectworkflow.api.ProjectAccess;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** The projects that a list or a figure covers. */
public final class VisibleProjects {

    private VisibleProjects() {}

    /**
     * Those of {@code asked} that the caller may see, or without any asked for all of these; empty if nothing limits
     * them. One that the caller may not see adds nothing, as one that does not exist.
     */
    public static Optional<Set<String>> of(ProjectAccess access, Set<String> asked) {
        if (!asked.isEmpty()) {
            return Optional.of(asked.stream().filter(access::allows).collect(Collectors.toUnmodifiableSet()));
        }
        return access.every() ? Optional.empty() : Optional.of(access.keys());
    }
}
