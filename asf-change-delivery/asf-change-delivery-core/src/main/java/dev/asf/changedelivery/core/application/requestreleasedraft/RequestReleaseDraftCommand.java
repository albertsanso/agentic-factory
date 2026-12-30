package dev.asf.changedelivery.core.application.requestreleasedraft;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Asks an agent to draft the notes of a release. */
public class RequestReleaseDraftCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final String person;

    public RequestReleaseDraftCommand(String project, int number, String person) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.person = person;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public String person() {
        return person;
    }
}
