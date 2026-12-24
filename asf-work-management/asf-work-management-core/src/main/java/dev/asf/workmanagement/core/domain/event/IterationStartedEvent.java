package dev.asf.workmanagement.core.domain.event;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import org.albertsanso.commons.event.DomainEvent;

/** An iteration started with work on these requirements. */
public class IterationStartedEvent extends DomainEvent {

    private final String project;
    private final int iteration;
    private final List<Integer> requirements;
    private final Instant endsAt;
    private final String actor;

    private IterationStartedEvent(
            String project,
            int iteration,
            List<Integer> requirements,
            Instant endsAt,
            String actor) {
        super(ZonedDateTime.now(), project + "/" + iteration);
        this.project = project;
        this.iteration = iteration;
        this.requirements = requirements;
        this.endsAt = endsAt;
        this.actor = actor;
    }

    public static IterationStartedEvent of(
            String project,
            int iteration,
            List<Integer> requirements,
            Instant endsAt,
            String actor) {
        return new IterationStartedEvent(project, iteration, requirements, endsAt, actor);
    }

    public String project() {
        return project;
    }

    public int iteration() {
        return iteration;
    }

    public List<Integer> requirements() {
        return requirements;
    }

    public Instant endsAt() {
        return endsAt;
    }

    public String actor() {
        return actor;
    }
}
