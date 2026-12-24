package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/**
 * A run that proposes the scope of an iteration ended, in place of the events of a run of a work item. {@code reason} is
 * null unless it failed.
 */
public class ProposalEndedEvent extends DomainEvent {

    private final RunId runId;
    private final WorkItemId proposalId;
    private final String outcome;
    private final String reason;
    private final int attempts;

    private ProposalEndedEvent(RunId runId, WorkItemId proposalId, String outcome, String reason, int attempts) {
        super(ZonedDateTime.now(), runId.toString());
        this.runId = runId;
        this.proposalId = proposalId;
        this.outcome = outcome;
        this.reason = reason;
        this.attempts = attempts;
    }

    public static ProposalEndedEvent of(
            RunId runId, WorkItemId proposalId, String outcome, String reason, int attempts) {
        return new ProposalEndedEvent(runId, proposalId, outcome, reason, attempts);
    }

    public RunId runId() {
        return runId;
    }

    public WorkItemId proposalId() {
        return proposalId;
    }

    public String outcome() {
        return outcome;
    }

    public String reason() {
        return reason;
    }

    public int attempts() {
        return attempts;
    }
}
