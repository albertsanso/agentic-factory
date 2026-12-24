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
    private final String urgentReason;

    public SubmitIntentCommand(String channel, String requester, String repository, String text) {
        this(channel, requester, repository, text, null);
    }

    /** {@code urgentReason} says why the work cannot wait for the next iteration, or is null. */
    public SubmitIntentCommand(
            String channel, String requester, String repository, String text, String urgentReason) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.channel = channel;
        this.requester = requester;
        this.repository = repository;
        this.text = text;
        this.urgentReason = urgentReason;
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

    public String urgentReason() {
        return urgentReason;
    }
}
