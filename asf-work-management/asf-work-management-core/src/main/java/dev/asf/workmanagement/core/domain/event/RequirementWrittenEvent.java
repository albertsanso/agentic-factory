package dev.asf.workmanagement.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** Somebody wrote a version of a requirement. The first one is the requirement itself. */
public class RequirementWrittenEvent extends DomainEvent {

    private final String project;
    private final int number;
    private final int version;
    private final String actor;

    private RequirementWrittenEvent(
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

    public static RequirementWrittenEvent of(
            String project,
            int number,
            int version,
            String actor) {
        return new RequirementWrittenEvent(project, number, version, actor);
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
