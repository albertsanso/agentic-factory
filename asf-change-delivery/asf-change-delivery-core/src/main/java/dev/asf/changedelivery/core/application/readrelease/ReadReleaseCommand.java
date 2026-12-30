package dev.asf.changedelivery.core.application.readrelease;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Reads the commits of a draft from the platform. It runs outside any workflow, as it takes many calls. */
public class ReadReleaseCommand extends DomainCommand {

    private final String project;
    private final int number;

    public ReadReleaseCommand(String project, int number) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }
}
