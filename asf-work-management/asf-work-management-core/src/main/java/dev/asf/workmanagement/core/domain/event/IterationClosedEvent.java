package dev.asf.workmanagement.core.domain.event;

import java.time.ZonedDateTime;
import java.util.List;
import org.albertsanso.commons.event.DomainEvent;

/** An iteration was closed, with what was decided about each unfinished requirement. */
public class IterationClosedEvent extends DomainEvent {

    private final String project;
    private final int iteration;
    private final List<Integer> carriedOver;
    private final List<Integer> returned;
    private final String actor;

    private IterationClosedEvent(
            String project,
            int iteration,
            List<Integer> carriedOver,
            List<Integer> returned,
            String actor) {
        super(ZonedDateTime.now(), project + "/" + iteration);
        this.project = project;
        this.iteration = iteration;
        this.carriedOver = carriedOver;
        this.returned = returned;
        this.actor = actor;
    }

    public static IterationClosedEvent of(
            String project,
            int iteration,
            List<Integer> carriedOver,
            List<Integer> returned,
            String actor) {
        return new IterationClosedEvent(project, iteration, carriedOver, returned, actor);
    }

    public String project() {
        return project;
    }

    public int iteration() {
        return iteration;
    }

    public List<Integer> carriedOver() {
        return carriedOver;
    }

    public List<Integer> returned() {
        return returned;
    }

    public String actor() {
        return actor;
    }
}
