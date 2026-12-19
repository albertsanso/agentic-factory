package dev.asf.agentexecution.core.domain.model;

import dev.asf.agentexecution.core.domain.event.ModelUsageRecordedEvent;
import dev.asf.platform.kernel.RunId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: a model call that the provider answered, with one {@link ModelUsage} per model that
 * attempted it. It is not part of its {@link Run}, because usage also arrives after a run has ended and must
 * not wait for the lock on the run.
 */
public class ModelCall extends Entity {

    private final UUID id;
    private final RunId runId;
    private final Instant answeredAt;
    private final List<ModelUsage> usages;
    private final List<Redaction> redactions;
    private final ModelCallContent content;

    private ModelCall(
            UUID id,
            RunId runId,
            Instant answeredAt,
            List<ModelUsage> usages,
            List<Redaction> redactions,
            ModelCallContent content) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.runId = Objects.requireNonNull(runId, "runId must not be null");
        this.answeredAt = Objects.requireNonNull(answeredAt, "answeredAt must not be null");
        this.usages = List.copyOf(usages);
        this.redactions = redactions.stream().distinct().toList();
        this.content = content;
        if (this.usages.isEmpty()) {
            throw new IllegalArgumentException("A model call needs the usage of at least one attempt");
        }
    }

    /** A call that was just reported. {@code task} is that of its run. */
    public static ModelCall createNew(
            UUID id,
            RunId runId,
            RunTask task,
            Instant answeredAt,
            List<ModelUsage> usages,
            List<Redaction> redactions,
            ModelCallContent content) {
        var call = new ModelCall(id, runId, answeredAt, usages, redactions, content);
        call.publishEvent(ModelUsageRecordedEvent.of(
                id,
                runId,
                task.workItemId(),
                task.stage(),
                task.agentRole(),
                answeredAt,
                call.usages,
                call.redactions,
                content == null || content.body() == null ? null : content.sha256()));
        return call;
    }

    public UUID id() {
        return id;
    }

    public RunId runId() {
        return runId;
    }

    public Instant answeredAt() {
        return answeredAt;
    }

    public List<ModelUsage> usages() {
        return usages;
    }

    /** What was redacted from the turns that are new in this call, once for each place and kind. */
    public List<Redaction> redactions() {
        return redactions;
    }

    /** What the call said, for transcripts; null if the report held none. The event never holds it. */
    public ModelCallContent content() {
        return content;
    }
}
