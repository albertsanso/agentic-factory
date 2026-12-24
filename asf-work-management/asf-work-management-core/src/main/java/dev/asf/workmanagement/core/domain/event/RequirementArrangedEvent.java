package dev.asf.workmanagement.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** Somebody changed what belongs to no version: priority, owner or place in an epic. Null is none. */
public class RequirementArrangedEvent extends DomainEvent {

    private final String project;
    private final int number;
    private final Integer priorityFrom;
    private final Integer priorityTo;
    private final String ownerFrom;
    private final String ownerTo;
    private final Integer parentFrom;
    private final Integer parentTo;
    private final String actor;

    private RequirementArrangedEvent(
            String project,
            int number,
            Integer priorityFrom,
            Integer priorityTo,
            String ownerFrom,
            String ownerTo,
            Integer parentFrom,
            Integer parentTo,
            String actor) {
        super(ZonedDateTime.now(), project + "/" + number);
        this.project = project;
        this.number = number;
        this.priorityFrom = priorityFrom;
        this.priorityTo = priorityTo;
        this.ownerFrom = ownerFrom;
        this.ownerTo = ownerTo;
        this.parentFrom = parentFrom;
        this.parentTo = parentTo;
        this.actor = actor;
    }

    public static RequirementArrangedEvent of(
            String project,
            int number,
            Integer priorityFrom,
            Integer priorityTo,
            String ownerFrom,
            String ownerTo,
            Integer parentFrom,
            Integer parentTo,
            String actor) {
        return new RequirementArrangedEvent(project, number, priorityFrom, priorityTo, ownerFrom, ownerTo, parentFrom, parentTo, actor);
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public Integer priorityFrom() {
        return priorityFrom;
    }

    public Integer priorityTo() {
        return priorityTo;
    }

    public String ownerFrom() {
        return ownerFrom;
    }

    public String ownerTo() {
        return ownerTo;
    }

    public Integer parentFrom() {
        return parentFrom;
    }

    public Integer parentTo() {
        return parentTo;
    }

    public String actor() {
        return actor;
    }
}
