package dev.asf.changedelivery.core.application.deciderelease;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** An approval or refusal of the content that {@code digest} names. {@code signed} says that the person confirmed it with their password. */
public class DecideReleaseCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final String digest;
    private final String role;
    private final boolean approved;
    private final String comment;
    private final String person;
    private final boolean signed;

    public DecideReleaseCommand(
            String project,
            int number,
            String digest,
            String role,
            boolean approved,
            String comment,
            String person,
            boolean signed) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.digest = digest;
        this.role = role;
        this.approved = approved;
        this.comment = comment;
        this.person = person;
        this.signed = signed;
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

    public String person() {
        return person;
    }

    public boolean signed() {
        return signed;
    }
}
