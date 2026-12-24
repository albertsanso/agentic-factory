package dev.asf.projectworkflow.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.List;

/** {@code actor} changed settings of a project. */
public record ProjectChanged(String project, List<ProjectSettingChange> changes, String actor) implements DomainEvent {

    public ProjectChanged {
        changes = List.copyOf(changes);
    }
}
