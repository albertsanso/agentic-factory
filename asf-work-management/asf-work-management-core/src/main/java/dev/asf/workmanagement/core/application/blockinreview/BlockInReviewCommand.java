package dev.asf.workmanagement.core.application.blockinreview;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.Clarification;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Blocks a work item in review at {@code stage}, because feedback on the pull request of the run {@code after} arrived and the rounds are used up. Repeating it has no effect. */
public class BlockInReviewCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final RunId after;
    private final String stage;
    private final String reason;
    private final Clarification.Kind kind;
    private final String text;
    private final List<String> roundsUsedBy;

    public BlockInReviewCommand(WorkItemId workItemId, RunId after, String stage, String reason, Clarification.Kind kind, String text, List<String> roundsUsedBy) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.after = after;
        this.stage = stage;
        this.reason = reason;
        this.kind = kind;
        this.text = text;
        this.roundsUsedBy = List.copyOf(roundsUsedBy);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId after() {
        return after;
    }

    public String stage() {
        return stage;
    }

    public String reason() {
        return reason;
    }

    public Clarification.Kind kind() {
        return kind;
    }

    public String text() {
        return text;
    }

    /** The agent roles that took part in the rework rounds if these are used up; otherwise empty. */
    public List<String> roundsUsedBy() {
        return roundsUsedBy;
    }
}
