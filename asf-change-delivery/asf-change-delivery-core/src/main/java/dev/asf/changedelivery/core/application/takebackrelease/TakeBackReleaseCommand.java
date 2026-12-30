package dev.asf.changedelivery.core.application.takebackrelease;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Returns a release that waits for its sign-off to a draft. */
public class TakeBackReleaseCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int revision;
    private final String person;

    public TakeBackReleaseCommand(String project, int number, int revision, String person) {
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
