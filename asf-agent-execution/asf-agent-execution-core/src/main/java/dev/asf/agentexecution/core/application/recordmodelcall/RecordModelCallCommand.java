package dev.asf.agentexecution.core.application.recordmodelcall;

import dev.asf.agentexecution.core.domain.model.ModelUsage;
import dev.asf.agentexecution.core.domain.model.Redaction;
import dev.asf.platform.kernel.RunId;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Fails if there is no such run. Recording the same call ID again has no effect. */
public class RecordModelCallCommand extends DomainCommand {

    private final UUID callId;
    private final RunId runId;
    private final Instant answeredAt;
    private final List<ModelUsage> usages;
    private final List<Redaction> redactions;
    private final Content content;

    /** What the call said; {@code attempt} and {@code body} as in the report. */
    public record Content(int attempt, int firstTurn, String omitted, String body) {}

    public RecordModelCallCommand(
            UUID callId,
            RunId runId,
            Instant answeredAt,
            List<ModelUsage> usages,
            List<Redaction> redactions,
            Content content) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.callId = callId;
        this.runId = runId;
        this.answeredAt = answeredAt;
        this.usages = usages;
        this.redactions = redactions;
        this.content = content;
    }

    public RecordModelCallCommand(
            UUID callId, RunId runId, Instant answeredAt, List<ModelUsage> usages, List<Redaction> redactions) {
        this(callId, runId, answeredAt, usages, redactions, null);
    }

    /** Null if the report held no content. */
    public Content content() {
        return content;
    }

    public UUID callId() {
        return callId;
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

    public List<Redaction> redactions() {
        return redactions;
    }
}
