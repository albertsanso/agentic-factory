package dev.asf.projectworkflow.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.List;

/** A project was set up by {@code actor}. */
public record ProjectSetUp(String project, List<ProjectSettingChange> changes, String actor) implements DomainEvent {

    public ProjectSetUp {
        changes = List.copyOf(changes);
    }
}
