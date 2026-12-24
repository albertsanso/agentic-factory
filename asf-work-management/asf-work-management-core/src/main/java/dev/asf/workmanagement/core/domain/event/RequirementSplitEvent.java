package dev.asf.workmanagement.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** A version was split into work items, by {@code actor} or, if that is null, by an agent. */
public class RequirementSplitEvent extends DomainEvent {

    private final String project;
    private final int number;
    private final int version;
    private final int slices;
    private final String actor;

    private RequirementSplitEvent(
            String project,
            int number,
            int version,
            int slices,
            String actor) {
        super(ZonedDateTime.now(), project + "/" + number);
        this.project = project;
        this.number = number;
        this.version = version;
        this.slices = slices;
        this.actor = actor;
    }

    public static RequirementSplitEvent of(
            String project,
            int number,
            int version,
            int slices,
            String actor) {
        return new RequirementSplitEvent(project, number, version, slices, actor);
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

    public int slices() {
        return slices;
    }

    public String actor() {
        return actor;
    }
}
