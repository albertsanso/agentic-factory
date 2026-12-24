package dev.asf.workmanagement.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** Somebody submitted a scope, or a change of one, for approval. {@code change} is null for the scope itself. */
public class ScopeSubmittedEvent extends DomainEvent {

    private final String project;
    private final int iteration;
    private final Integer change;
    private final String digest;
    private final String actor;

    private ScopeSubmittedEvent(
            String project,
            int iteration,
            Integer change,
            String digest,
            String actor) {
        super(ZonedDateTime.now(), project + "/" + iteration);
        this.project = project;
        this.iteration = iteration;
        this.change = change;
        this.digest = digest;
        this.actor = actor;
    }

    public static ScopeSubmittedEvent of(
            String project,
            int iteration,
            Integer change,
            String digest,
            String actor) {
        return new ScopeSubmittedEvent(project, iteration, change, digest, actor);
    }

    public String project() {
        return project;
    }

    public int iteration() {
        return iteration;
    }

    public Integer change() {
        return change;
    }

    public String digest() {
        return digest;
    }

    public String actor() {
        return actor;
    }
}
