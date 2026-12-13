package dev.asf.workmanagement.core.application.submitintent;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Records an intent and creates its work item. Answers with the {@code WorkItemId}. */
public class SubmitIntentCommand extends DomainCommand {

    private final String channel;
    private final String requester;
    private final String repository;
    private final String text;

    public SubmitIntentCommand(String channel, String requester, String repository, String text) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.channel = channel;
        this.requester = requester;
        this.repository = repository;
        this.text = text;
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

    public String text() {
        return text;
    }
}
