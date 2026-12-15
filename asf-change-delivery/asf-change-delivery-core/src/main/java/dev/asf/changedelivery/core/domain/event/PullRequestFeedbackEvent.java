package dev.asf.changedelivery.core.domain.event;

import dev.asf.changedelivery.core.domain.model.FeedbackKind;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** The open pull request sent feedback back to the agents. */
public class PullRequestFeedbackEvent extends DomainEvent {

    private final WorkItemId workItemId;
    private final RunId runId;
    private final UUID feedbackId;
    private final List<FeedbackKind> kinds;
    private final String text;
    private final boolean countsAsRound;

    private PullRequestFeedbackEvent(WorkItemId workItemId, RunId runId, UUID feedbackId, List<FeedbackKind> kinds, String text, boolean countsAsRound) {
        super(ZonedDateTime.now(), workItemId.toString());
        this.workItemId = workItemId;
        this.runId = runId;
        this.feedbackId = feedbackId;
        this.kinds = kinds;
        this.text = text;
        this.countsAsRound = countsAsRound;
    }

    public static PullRequestFeedbackEvent of(WorkItemId workItemId, RunId runId, UUID feedbackId, List<FeedbackKind> kinds, String text, boolean countsAsRound) {
        return new PullRequestFeedbackEvent(workItemId, runId, feedbackId, kinds, text, countsAsRound);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }

    public UUID feedbackId() {
        return feedbackId;
    }

    public List<FeedbackKind> kinds() {
        return kinds;
    }

    public String text() {
        return text;
    }

    public boolean countsAsRound() {
        return countsAsRound;
    }
}
