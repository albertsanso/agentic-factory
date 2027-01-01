package dev.asf.workmanagement.core.application.answerasrequester;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * The answer of a user to one question of a work item, given outside the HTTP API: it fails with a
 * {@code WorkItemRejection} if the user may not submit intents to the project of the work, or if the work item asks
 * another question by now.
 */
public class AnswerAsRequesterCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String user;
    private final String question;
    private final String answer;

    public AnswerAsRequesterCommand(WorkItemId workItemId, String user, String question, String answer) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.user = Objects.requireNonNull(user, "user must not be null");
        this.question = Objects.requireNonNull(question, "question must not be null");
        this.answer = answer;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String user() {
        return user;
    }

    public String question() {
        return question;
    }

    public String answer() {
        return answer;
    }
}
