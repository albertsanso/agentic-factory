package dev.asf.projectworkflow.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.List;

/**
 * {@code actor} published a workflow version in the portal. The changes to the version that it is based on hold names,
 * tiers and numbers only, and {@code projects} are the keys of those that move to it, at once or later.
 */
public record WorkflowVersionPublished(
        String version,
        String base,
        List<ProjectSettingChange> changes,
        boolean lessControl,
        List<String> projects,
        String actor)
        implements DomainEvent {

    public WorkflowVersionPublished {
        changes = List.copyOf(changes);
        projects = List.copyOf(projects);
    }
}
