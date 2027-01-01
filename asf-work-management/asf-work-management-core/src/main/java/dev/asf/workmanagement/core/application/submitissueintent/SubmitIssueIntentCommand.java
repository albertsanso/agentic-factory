package dev.asf.workmanagement.core.application.submitissueintent;

import dev.asf.workmanagement.core.domain.model.IssueLink;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Starts the work that a label on an issue asks for. {@code label} identifies the label that was set: the same one
 * gives the same work item. Answers with the {@code WorkItemId}, or fails with an {@code IssueRefusal}.
 */
public class SubmitIssueIntentCommand extends DomainCommand {

    private final String label;
    private final String requester;
    private final String repository;
    private final String title;
    private final String description;
    private final IssueLink issue;

    public SubmitIssueIntentCommand(
            String label, String requester, String repository, String title, String description, IssueLink issue) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.label = Objects.requireNonNull(label, "label must not be null");
        this.requester = Objects.requireNonNull(requester, "requester must not be null");
        this.repository = repository;
        this.title = title;
        this.description = description;
        this.issue = issue;
    }

    public String label() {
        return label;
    }

    public String requester() {
        return requester;
    }

    public String repository() {
        return repository;
    }

    public String title() {
        return title;
    }

    public String description() {
        return description;
    }

    public IssueLink issue() {
        return issue;
    }
}
