package dev.asf.workmanagement.core.application.requesttests;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * A person asks for tests for {@code path} of a repository; {@code notes} may be null. Answers with the ID of the
 * work item that writes them.
 */
public class RequestTestsCommand extends DomainCommand {

    private final String channel;
    private final String requester;
    private final String repository;
    private final String path;
    private final String notes;

    public RequestTestsCommand(String channel, String requester, String repository, String path, String notes) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.channel = channel;
        this.requester = requester;
        this.repository = repository;
        this.path = path;
        this.notes = notes;
    }

    public String channel() {
        return channel;
    }

    public String requester() {
        return requester;
    }

    public String repository() {
        return repository;
    }

    public String path() {
        return path;
    }

    public String notes() {
        return notes;
    }
}
