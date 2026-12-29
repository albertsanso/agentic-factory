package dev.asf.governance.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** The decision that closed a gate. {@code comment} is null for an approval. */
public class GateDecidedEvent extends DomainEvent {

    private final UUID gateId;
    private final WorkItemId workItemId;
    private final String stage;
    private final RunId runId;
    private final boolean approved;
    private final String approver;
    private final String comment;
    private final Instant openedAt;
    private final Boolean signed;

    private GateDecidedEvent(
            UUID gateId,
            WorkItemId workItemId,
            String stage,
            RunId runId,
            boolean approved,
            String approver,
            String comment,
            Instant openedAt,
            Boolean signed) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.gateId = gateId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.runId = runId;
        this.approved = approved;
        this.approver = approver;
        this.comment = comment;
        this.openedAt = openedAt;
        this.signed = signed;
    }

    public static GateDecidedEvent of(
            UUID gateId,
            WorkItemId workItemId,
            String stage,
            RunId runId,
            boolean approved,
            String approver,
            String comment,
            Instant openedAt,
            Boolean signed) {
        return new GateDecidedEvent(gateId, workItemId, stage, runId, approved, approver, comment, openedAt, signed);
    }

    public UUID gateId() {
        return gateId;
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

    public boolean approved() {
        return approved;
    }

    public String approver() {
        return approver;
    }

    public String comment() {
        return comment;
    }

    /** Whether the approval was signed; null for a request for changes. */
    public Boolean signed() {
        return signed;
    }

    /** When the gate that was decided opened. */
    public Instant openedAt() {
        return openedAt;
    }
}
