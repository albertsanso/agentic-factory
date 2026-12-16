package dev.asf.agentexecution.core.domain.event;

import dev.asf.agentexecution.core.domain.model.ContentDigest;
import dev.asf.agentexecution.core.domain.model.ToolCall;
import dev.asf.agentexecution.core.domain.model.ToolCallDecision;
import dev.asf.agentexecution.core.domain.model.ToolCallOutcome;
import dev.asf.platform.kernel.RunId;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** A tool call was denied or has finished. Other contexts see it as {@code ToolInvoked}. */
public class ToolInvokedEvent extends DomainEvent {

    private final UUID toolCallId;
    private final RunId runId;
    private final int attempt;
    private final String callId;
    private final String tool;
    private final Instant admittedAt;
    private final ToolCallDecision decision;
    private final String reason;
    private final ContentDigest arguments;
    private final ToolCallOutcome outcome;
    private final Duration duration;
    private final ContentDigest result;

    private ToolInvokedEvent(ToolCall call) {
        super(ZonedDateTime.now(), call.id().toString());
        this.toolCallId = call.id();
        this.runId = call.runId();
        this.attempt = call.attempt();
        this.callId = call.callId();
        this.tool = call.tool();
        this.admittedAt = call.admittedAt();
        this.decision = call.decision();
        this.reason = call.reason();
        this.arguments = call.arguments();
        this.outcome = call.outcome();
        this.duration = call.duration();
        this.result = call.result();
    }

    public static ToolInvokedEvent of(ToolCall call) {
        return new ToolInvokedEvent(call);
    }

    public UUID toolCallId() {
        return toolCallId;
    }

    public RunId runId() {
        return runId;
    }

    public int attempt() {
        return attempt;
    }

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

    public String reason() {
        return reason;
    }

    public ContentDigest arguments() {
        return arguments;
    }

    public ToolCallOutcome outcome() {
        return outcome;
    }

    public Duration duration() {
        return duration;
    }

    public ContentDigest result() {
        return result;
    }
}
