package dev.asf.projectworkflow.core.domain.event;

import dev.asf.projectworkflow.core.domain.model.ProjectChange;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** A project was set up. */
public class ProjectSetUpEvent extends DomainEvent {

    private final String project;
    private final List<ProjectChange> changes;
    private final String actor;

    private ProjectSetUpEvent(String project, List<ProjectChange> changes, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.changes = List.copyOf(changes);
        this.actor = actor;
    }

    public static ProjectSetUpEvent of(String project, List<ProjectChange> changes, String actor) {
        return new ProjectSetUpEvent(project, changes, actor);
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
