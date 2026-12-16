package dev.asf.agentexecution.core.domain.model;

import dev.asf.agentexecution.core.domain.event.ToolInvokedEvent;
import dev.asf.platform.kernel.RunId;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: a tool call that an attempt of a {@link Run} asked for. It holds no content of the arguments
 * or the result. It records one event: when it is denied, or when it finishes.
 */
public class ToolCall extends Entity {

    private final UUID id;
    private final RunId runId;
    private final int attempt;
    private final String callId;
    private final String tool;
    private final Instant admittedAt;
    private final ToolCallDecision decision;
    private final String reason;
    private final ContentDigest arguments;
    private ToolCallOutcome outcome;
    private Duration duration;
    private ContentDigest result;

    private ToolCall(
            UUID id,
            RunId runId,
            int attempt,
            String callId,
            String tool,
            Instant admittedAt,
            ToolCallDecision decision,
            String reason,
            ContentDigest arguments,
            ToolCallOutcome outcome,
            Duration duration,
            ContentDigest result) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.runId = Objects.requireNonNull(runId, "runId must not be null");
        this.attempt = attempt;
        this.callId = callId;
        this.tool = Objects.requireNonNull(tool, "tool must not be null");
        this.admittedAt = Objects.requireNonNull(admittedAt, "admittedAt must not be null");
        this.decision = Objects.requireNonNull(decision, "decision must not be null");
        this.reason = reason;
        this.arguments = Objects.requireNonNull(arguments, "arguments must not be null");
        this.outcome = outcome;
        this.duration = duration;
        this.result = result;
    }

    /** A call that may run. {@code callId} is null if the caller gave none. */
    public static ToolCall allowed(
            UUID id, RunId runId, int attempt, String callId, String tool, ContentDigest arguments, Instant at) {
        return new ToolCall(
                id, runId, attempt, callId, tool, at, ToolCallDecision.ALLOWED, null, arguments, null, null, null);
    }

    /** A call that must not run, which ends at once. */
    public static ToolCall denied(
            UUID id,
            RunId runId,
            int attempt,
            String callId,
            String tool,
            ContentDigest arguments,
            String reason,
            Instant at) {
        Objects.requireNonNull(reason, "a denied call needs a reason");
        var call = new ToolCall(
                id, runId, attempt, callId, tool, at, ToolCallDecision.DENIED, reason, arguments, null, null, null);
        call.publishEvent(ToolInvokedEvent.of(call));
        return call;
    }

    /** A call loaded from storage: no events. */
    public static ToolCall createExisting(
            UUID id,
            RunId runId,
            int attempt,
            String callId,
            String tool,
            Instant admittedAt,
            ToolCallDecision decision,
            String reason,
            ContentDigest arguments,
            ToolCallOutcome outcome,
            Duration duration,
            ContentDigest result) {
        return new ToolCall(
                id, runId, attempt, callId, tool, admittedAt, decision, reason, arguments, outcome, duration, result);
    }

    /**
     * {@code duration} and {@code result} may be null, as nobody knows them for some outcomes. Returns false, and
     * changes nothing, if the call was denied or has finished already.
     */
    public boolean finish(ToolCallOutcome outcome, Duration duration, ContentDigest result) {
        Objects.requireNonNull(outcome, "outcome must not be null");
        if (decision != ToolCallDecision.ALLOWED || this.outcome != null) {
            return false;
        }
        this.outcome = outcome;
        this.duration = duration;
        this.result = result;
        publishEvent(ToolInvokedEvent.of(this));
        return true;
    }

    public UUID id() {
        return id;
    }

    public RunId runId() {
        return runId;
    }

    public int attempt() {
        return attempt;
    }

    /** The idempotency key; null if the caller gave none. */
    public String callId() {
        return callId;
    }

    public String tool() {
        return tool;
    }

    public Instant admittedAt() {
        return admittedAt;
    }

    public ToolCallDecision decision() {
        return decision;
    }

    /** Null unless the call was denied. */
    public String reason() {
        return reason;
    }

    public ContentDigest arguments() {
        return arguments;
    }

    /** Null until the call finishes, and for a denied one. */
    public ToolCallOutcome outcome() {
        return outcome;
    }

    public Duration duration() {
        return duration;
    }

    /** Null without a result. */
    public ContentDigest result() {
        return result;
    }
}
