package dev.asf.workmanagement.core.application.revisework;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.Clarification;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Returns to {@code stage} because of feedback on the pull request of the run {@code after}. Repeating it leaves the work item unchanged and gives the same answer: whether the run {@code runId} may be requested. */
public class ReviseWorkCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String stage;
    private final RunId runId;
    private final RunId after;
    private final Clarification.Kind kind;
    private final String text;
    private final boolean countsAsRound;

    public ReviseWorkCommand(WorkItemId workItemId, String stage, RunId runId, RunId after, Clarification.Kind kind, String text, boolean countsAsRound) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.stage = stage;
        this.runId = runId;
        this.after = after;
        this.kind = kind;
        this.text = text;
        this.countsAsRound = countsAsRound;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public RunId runId() {
        return runId;
    }

    public RunId after() {
        return after;
    }

    public Clarification.Kind kind() {
        return kind;
    }

    public String text() {
        return text;
    }

    public boolean countsAsRound() {
        return countsAsRound;
    }
}
