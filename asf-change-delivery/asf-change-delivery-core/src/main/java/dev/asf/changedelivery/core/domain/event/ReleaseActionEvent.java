package dev.asf.changedelivery.core.domain.event;

import java.time.ZonedDateTime;
import java.util.List;
import org.albertsanso.commons.event.DomainEvent;

/**
 * What a person did to a release, or that its last signature was given. It holds no text of notes, statements or
 * comments. {@code digest} is null for a release that was not submitted; {@code role}, {@code approved} and
 * {@code signed} are those of a decision, and {@code covers} the open points of a statement, or the repository that was
 * tagged.
 */
public class ReleaseActionEvent extends DomainEvent {

    public enum Action {
        PREPARED,
        CHANGED,
        STATEMENT_MADE,
        STATEMENT_WITHDRAWN,
        SUBMITTED,
        TAKEN_BACK,
        DECIDED,
        SIGNED,
        TAGGED,
        CANCELLED
    }

    private final Action action;
    private final String project;
    private final int number;
    private final String version;
    private final String digest;
    private final String actor;
    private final String role;
    private final boolean approved;
    private final boolean signed;
    private final List<String> covers;

    public ReleaseActionEvent(
            Action action,
            String project,
            int number,
            String version,
            String digest,
            String actor,
            String role,
            boolean approved,
            boolean signed,
            List<String> covers) {
        super(ZonedDateTime.now(), project + "/" + number);
        this.action = action;
        this.project = project;
        this.number = number;
        this.version = version;
        this.digest = digest;
        this.actor = actor;
        this.role = role;
        this.approved = approved;
        this.signed = signed;
        this.covers = List.copyOf(covers);
    }

    public Action action() {
        return action;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public String version() {
        return version;
    }

    public String digest() {
        return digest;
    }

    public String actor() {
        return actor;
    }

    public String role() {
        return role;
    }

    public boolean approved() {
        return approved;
    }

    public boolean signed() {
        return signed;
    }

    public List<String> covers() {
        return covers;
    }
}
