package dev.asf.changedelivery.core.application.changerelease;

import java.util.Map;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Changes a draft. {@code commits} replaces the chosen commit of the repositories that it names, null meaning the latest one; {@code notes} is null to leave them. With {@code read} the commits are read again even if they are the same. */
public class ChangeReleaseCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final int revision;
    private final Map<String, String> commits;
    private final String notes;
    private final boolean read;
    private final String person;

    public ChangeReleaseCommand(String project, int number, int revision, Map<String, String> commits, String notes, boolean read, String person) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.revision = revision;
        this.commits = commits;
        this.notes = notes;
        this.read = read;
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

    public Map<String, String> commits() {
        return commits;
    }

    public String notes() {
        return notes;
    }

    public boolean read() {
        return read;
    }

    public String person() {
        return person;
    }
}
