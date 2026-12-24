package dev.asf.workmanagement.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** Somebody started the work of a version in continuous flow. */
public class RequirementStartedEvent extends DomainEvent {

    private final String project;
    private final int number;
    private final int version;
    private final String actor;

    private RequirementStartedEvent(
            String project,
            int number,
            int version,
            String actor) {
        super(ZonedDateTime.now(), project + "/" + number);
        this.project = project;
        this.number = number;
        this.version = version;
        this.actor = actor;
    }

    public static RequirementStartedEvent of(
            String project,
            int number,
            int version,
            String actor) {
        return new RequirementStartedEvent(project, number, version, actor);
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public int version() {
        return version;
    }

    public String actor() {
        return actor;
    }
}
