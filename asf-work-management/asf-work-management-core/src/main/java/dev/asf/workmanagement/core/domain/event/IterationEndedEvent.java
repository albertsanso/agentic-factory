package dev.asf.workmanagement.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** An iteration went into review. {@code actor} is null if its time was over. */
public class IterationEndedEvent extends DomainEvent {

    private final String project;
    private final int iteration;
    private final String actor;

    private IterationEndedEvent(
            String project,
            int iteration,
            String actor) {
        super(ZonedDateTime.now(), project + "/" + iteration);
        this.project = project;
        this.iteration = iteration;
        this.actor = actor;
    }

    public static IterationEndedEvent of(
            String project,
            int iteration,
            String actor) {
        return new IterationEndedEvent(project, iteration, actor);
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
