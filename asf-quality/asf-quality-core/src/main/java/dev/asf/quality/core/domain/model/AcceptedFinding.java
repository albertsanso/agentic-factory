package dev.asf.quality.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.domain.event.FindingAcceptedEvent;
import java.util.Objects;
import org.albertsanso.commons.model.Entity;

/** Aggregate root: a finding of one work item that a person accepted as a false positive. It is never changed. */
public class AcceptedFinding extends Entity {

    private final WorkItemId workItemId;
    private final String fingerprint;
    private final Acceptance acceptance;

    private AcceptedFinding(WorkItemId workItemId, String fingerprint, Acceptance acceptance) {
        this.workItemId = Objects.requireNonNull(workItemId);
        this.fingerprint = Objects.requireNonNull(fingerprint);
        this.acceptance = Objects.requireNonNull(acceptance);
    }

    public static AcceptedFinding accept(WorkItemId workItemId, String fingerprint, Acceptance acceptance) {
        var accepted = new AcceptedFinding(workItemId, fingerprint, acceptance);
        accepted.publishEvent(FindingAcceptedEvent.of(workItemId, fingerprint, acceptance.by()));
        return accepted;
    }

    /** One loaded from storage: no events. */
    public static AcceptedFinding createExisting(WorkItemId workItemId, String fingerprint, Acceptance acceptance) {
        return new AcceptedFinding(workItemId, fingerprint, acceptance);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String fingerprint() {
        return fingerprint;
    }

    public Acceptance acceptance() {
        return acceptance;
    }
}
