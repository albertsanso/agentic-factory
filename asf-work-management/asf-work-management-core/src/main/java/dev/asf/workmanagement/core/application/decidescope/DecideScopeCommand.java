package dev.asf.workmanagement.core.application.decidescope;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Approves or refuses the scope with this {@code digest} for one role. Fails with a {@code PlanningRefusal}. */
public class DecideScopeCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final String digest;
    private final String role;
    private final boolean approved;
    private final String comment;
    private final String actor;
    private final boolean signed;

    public DecideScopeCommand(
            String project,
            int number,
            String digest,
            String role,
            boolean approved,
            String comment,
            String actor) {
        this(project, number, digest, role, approved, comment, actor, false);
    }

    public DecideScopeCommand(
            String project,
            int number,
            String digest,
            String role,
            boolean approved,
            String comment,
            String actor,
            boolean signed) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.digest = digest;
        this.role = role;
        this.approved = approved;
        this.comment = comment;
        this.actor = actor;
        this.signed = signed;
    }

    /** Whether the person confirmed this with their password, which whoever pushes the command has checked. */
    public boolean signed() {
        return signed;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public String digest() {
        return digest;
    }

    public String role() {
        return role;
    }

    public boolean approved() {
        return approved;
    }

    public String comment() {
        return comment;
    }

    public String actor() {
        return actor;
    }
}
