package dev.asf.projectworkflow.core.application.publishworkflowdraft;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Publishes the draft of a workflow as a new version, if it is still the revision that the person looked at. Answers with
 * a {@code PublishedWorkflow}, or fails with a {@code WorkflowRefusal}. */
public class PublishWorkflowDraftCommand extends DomainCommand {

    private final String name;
    private final int revision;
    private final String reason;
    private final String actor;

    public PublishWorkflowDraftCommand(String name, int revision, String reason, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.name = name;
        this.revision = revision;
        this.reason = reason;
        this.actor = actor;
    }

    public String name() {
        return name;
    }

    public int revision() {
        return revision;
    }

    public String reason() {
        return reason;
    }

    public String actor() {
        return actor;
    }
}
