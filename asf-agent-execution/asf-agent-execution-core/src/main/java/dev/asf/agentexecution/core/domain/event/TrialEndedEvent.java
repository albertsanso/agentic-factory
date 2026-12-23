package dev.asf.agentexecution.core.domain.event;

import dev.asf.agentexecution.core.domain.model.FailureCause;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Duration;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/**
 * A trial ended, in place of the events of a run of a work item. Other contexts see it as {@code TrialEnded}.
 * {@code cause} is null unless it failed.
 */
public class TrialEndedEvent extends DomainEvent {

    private final RunId runId;
    private final WorkItemId trialId;
    private final String outcome;
    private final FailureCause cause;
    private final int attempts;
    private final Duration duration;

    private TrialEndedEvent(
            RunId runId, WorkItemId trialId, String outcome, FailureCause cause, int attempts, Duration duration) {
        super(ZonedDateTime.now(), runId.toString());
        this.runId = runId;
        this.trialId = trialId;
        this.outcome = outcome;
        this.cause = cause;
        this.attempts = attempts;
        this.duration = duration;
    }

    public static TrialEndedEvent of(
            RunId runId, WorkItemId trialId, String outcome, FailureCause cause, int attempts, Duration duration) {
        return new TrialEndedEvent(runId, trialId, outcome, cause, attempts, duration);
    }

    public RunId runId() {
        return runId;
    }

    public WorkItemId trialId() {
        return trialId;
    }

    /** {@code SUCCEEDED}, {@code DEFECTS_FOUND} or {@code FAILED}. */
    public String outcome() {
        return outcome;
    }

    public FailureCause cause() {
        return cause;
    }

    public int attempts() {
        return attempts;
    }

    /** From the claim of the attempt that ended it. */
    public Duration duration() {
        return duration;
    }
}
