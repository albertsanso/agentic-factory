package dev.asf.workmanagement.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** Somebody decided about a scope, or about a change of one, for one approver role. */
public class ScopeDecidedEvent extends DomainEvent {

    private final String project;
    private final int iteration;
    private final Integer change;
    private final boolean approved;
    private final String role;
    private final String digest;
    private final String actor;

    private ScopeDecidedEvent(
            String project,
            int iteration,
            Integer change,
            boolean approved,
            String role,
            String digest,
            String actor) {
        super(ZonedDateTime.now(), project + "/" + iteration);
        this.project = project;
        this.iteration = iteration;
        this.change = change;
        this.approved = approved;
        this.role = role;
        this.digest = digest;
        this.actor = actor;
    }

    public static ScopeDecidedEvent of(
            String project,
            int iteration,
            Integer change,
            boolean approved,
            String role,
            String digest,
            String actor) {
        return new ScopeDecidedEvent(project, iteration, change, approved, role, digest, actor);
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

    public boolean approved() {
        return approved;
    }

    public String role() {
        return role;
    }

    public String digest() {
        return digest;
    }

    public String actor() {
        return actor;
    }
}
