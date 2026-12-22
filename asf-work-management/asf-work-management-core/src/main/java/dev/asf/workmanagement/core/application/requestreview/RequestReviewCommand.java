package dev.asf.workmanagement.core.application.requestreview;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** A person asks for the review of a pull request. Answers with the ID of the work item that performs it. */
public class RequestReviewCommand extends DomainCommand {

    private final String channel;
    private final String requester;
    private final String repository;
    private final int pullRequest;

    public RequestReviewCommand(String channel, String requester, String repository, int pullRequest) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.channel = channel;
        this.requester = requester;
        this.repository = repository;
        this.pullRequest = pullRequest;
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

    public int pullRequest() {
        return pullRequest;
    }
}
