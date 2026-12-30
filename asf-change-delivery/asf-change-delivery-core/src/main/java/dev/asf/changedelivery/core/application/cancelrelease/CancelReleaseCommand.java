package dev.asf.changedelivery.core.application.cancelrelease;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Cancels a release that has no tag. */
public class CancelReleaseCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int revision;
    private final String person;

    public CancelReleaseCommand(String project, int number, int revision, String person) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.revision = revision;
        this.person = person;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public int revision() {
        return revision;
    }

    public String person() {
        return person;
    }
}
