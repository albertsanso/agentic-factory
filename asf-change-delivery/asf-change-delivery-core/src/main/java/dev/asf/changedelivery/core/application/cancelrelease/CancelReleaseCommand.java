package dev.asf.changedelivery.core.application.cancelrelease;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Cancels a release that has no tag. */
public class CancelReleaseCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int revision;

    public CancelReleaseCommand(String project, int number, int revision) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.revision = revision;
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
}
