package dev.asf.changedelivery.core.application.takereleasedraft;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** A person makes a draft the notes of the release. */
public class TakeReleaseDraftCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int revision;
    private final UUID draftId;
    private final String person;

    public TakeReleaseDraftCommand(String project, int number, int revision, UUID draftId, String person) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.revision = revision;
        this.draftId = draftId;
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

    public UUID draftId() {
        return draftId;
    }

    public String person() {
        return person;
    }
}
