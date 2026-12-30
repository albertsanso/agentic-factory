package dev.asf.workmanagement.core.application.decidescopechange;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Approves or refuses the change {@code id} with this {@code digest} for one role. The last approval applies it. Fails with a {@code PlanningRefusal}. */
public class DecideScopeChangeCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int id;
    private final String digest;
    private final String role;
    private final boolean approved;
    private final String comment;
    private final String actor;
    private final boolean signed;

    public DecideScopeChangeCommand(
            String project,
            int number,
            int id,
            String digest,
            String role,
            boolean approved,
            String comment,
            String actor) {
        this(project, number, id, digest, role, approved, comment, actor, false);
    }

    public DecideScopeChangeCommand(
            String project,
            int number,
            int id,
            String digest,
            String role,
            boolean approved,
            String comment,
            String actor,
            boolean signed) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.id = id;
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

    public int id() {
        return id;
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
