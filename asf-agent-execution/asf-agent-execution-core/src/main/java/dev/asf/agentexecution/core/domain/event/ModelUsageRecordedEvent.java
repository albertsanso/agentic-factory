package dev.asf.agentexecution.core.domain.event;

import dev.asf.agentexecution.core.domain.model.ModelUsage;
import dev.asf.agentexecution.core.domain.model.Redaction;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** A model call of a run was stored. Other contexts see it as {@code ModelUsageRecorded}. */
public class ModelUsageRecordedEvent extends DomainEvent {

    private final UUID callId;
    private final RunId runId;
    private final WorkItemId workItemId;
    private final String stage;
    private final String agentRole;
    private final Instant answeredAt;
    private final List<ModelUsage> usages;
    private final List<Redaction> redactions;
    private final String contentSha256;

    private ModelUsageRecordedEvent(
            UUID callId,
            RunId runId,
            WorkItemId workItemId,
            String stage,
            String agentRole,
            Instant answeredAt,
            List<ModelUsage> usages,
            List<Redaction> redactions,
            String contentSha256) {
        super(ZonedDateTime.now(), callId.toString());
        this.callId = callId;
        this.runId = runId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.agentRole = agentRole;
        this.answeredAt = answeredAt;
        this.usages = usages;
        this.redactions = redactions;
        this.contentSha256 = contentSha256;
    }

    public static ModelUsageRecordedEvent of(
            UUID callId,
            RunId runId,
            WorkItemId workItemId,
            String stage,
            String agentRole,
            Instant answeredAt,
            List<ModelUsage> usages,
            List<Redaction> redactions,
            String contentSha256) {
        return new ModelUsageRecordedEvent(
                callId, runId, workItemId, stage, agentRole, answeredAt, usages, redactions, contentSha256);
    }

    public UUID callId() {
        return callId;
    }

    public RunId runId() {
        return runId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public String agentRole() {
        return agentRole;
    }

    public Instant answeredAt() {
        return answeredAt;
    }

    public List<ModelUsage> usages() {
        return usages;
    }

    public List<Redaction> redactions() {
        return redactions;
    }

    /** The SHA-256 of the recorded content, null if the call has none or omitted it. */
    public String contentSha256() {
        return contentSha256;
    }
}
