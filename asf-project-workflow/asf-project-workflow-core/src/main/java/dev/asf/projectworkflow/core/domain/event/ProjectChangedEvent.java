package dev.asf.projectworkflow.core.domain.event;

import dev.asf.projectworkflow.core.domain.model.ProjectChange;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** The settings of a project were changed. */
public class ProjectChangedEvent extends DomainEvent {

    private final String project;
    private final List<ProjectChange> changes;
    private final String actor;

    private ProjectChangedEvent(String project, List<ProjectChange> changes, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.changes = List.copyOf(changes);
        this.actor = actor;
    }

    public static ProjectChangedEvent of(String project, List<ProjectChange> changes, String actor) {
        return new ProjectChangedEvent(project, changes, actor);
    }

    public String project() {
        return project;
    }

    public List<ProjectChange> changes() {
        return changes;
    }

    public String actor() {
        return actor;
    }
}
