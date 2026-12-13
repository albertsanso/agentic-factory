package dev.asf.workmanagement.core.application.answerworkitem;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Answers a blocked work item and runs its stage again. Fails with a {@code WorkItemRejection}. */
public class AnswerWorkItemCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String answer;

    public AnswerWorkItemCommand(WorkItemId workItemId, String answer) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.answer = answer;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String answer() {
        return answer;
    }
}
