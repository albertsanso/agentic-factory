package dev.asf.workmanagement.core.application.answerworkitem;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Answers a blocked work item and runs its stage again. Fails with a {@code WorkItemRejection}. */
public class AnswerWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String answer;
    private final String actor;
    private final String question;

    public AnswerWorkItemCommand(WorkItemId workItemId, String answer, String actor) {
        this(workItemId, answer, actor, null);
    }

    /** {@code question} is the digest of the question that is answered, or null to answer whatever blocks the work. */
    public AnswerWorkItemCommand(WorkItemId workItemId, String answer, String actor, String question) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.answer = answer;
        this.actor = java.util.Objects.requireNonNull(actor, "actor must not be null");
        this.question = question;
    }

    public String question() {
        return question;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String answer() {
        return answer;
    }

    /** The authenticated person who answered. */
    public String actor() {
        return actor;
    }
}
