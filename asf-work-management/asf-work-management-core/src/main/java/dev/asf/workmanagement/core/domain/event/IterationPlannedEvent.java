package dev.asf.workmanagement.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** Somebody began to plan an iteration. */
public class IterationPlannedEvent extends DomainEvent {

    private final String project;
    private final int iteration;
    private final String actor;

    private IterationPlannedEvent(
            String project,
            int iteration,
            String actor) {
        super(ZonedDateTime.now(), project + "/" + iteration);
        this.project = project;
        this.iteration = iteration;
        this.actor = actor;
    }

    public static IterationPlannedEvent of(
            String project,
            int iteration,
            String actor) {
        return new IterationPlannedEvent(project, iteration, actor);
    }

    public String project() {
        return project;
    }

    public int iteration() {
        return iteration;
    }

    public String actor() {
        return actor;
    }
}
