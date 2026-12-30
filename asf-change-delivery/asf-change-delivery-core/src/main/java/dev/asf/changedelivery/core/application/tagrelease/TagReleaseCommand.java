package dev.asf.changedelivery.core.application.tagrelease;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Tags the signed commits of a release that have no tag yet. Nothing happens for a release that is not signed. */
public class TagReleaseCommand extends DomainCommand {

    private final String project;
    private final int number;

    public TagReleaseCommand(String project, int number) {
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
