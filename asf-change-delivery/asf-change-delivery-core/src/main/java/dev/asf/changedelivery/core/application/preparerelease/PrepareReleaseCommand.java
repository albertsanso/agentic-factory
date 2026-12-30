package dev.asf.changedelivery.core.application.preparerelease;

import java.util.Map;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Prepares a release. {@code from} names, by repository, where the first one starts, and {@code commits} where it ends. Answers with its number. */
public class PrepareReleaseCommand extends DomainCommand {

    private final String project;
    private final String version;
    private final Map<String, String> from;
    private final Map<String, String> commits;
    private final String person;

    public PrepareReleaseCommand(String project, String version, Map<String, String> from, Map<String, String> commits, String person) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.version = version;
        this.from = from;
        this.commits = commits;
        this.person = person;
    }

    public String project() {
        return project;
    }

    public String version() {
        return version;
    }

    public Map<String, String> from() {
        return from;
    }

    public Map<String, String> commits() {
        return commits;
    }

    public String person() {
        return person;
    }
}
