package dev.asf.agentexecution.persistence.toolcall;

import dev.asf.agentexecution.core.domain.model.ToolCallDecision;
import dev.asf.agentexecution.core.domain.model.ToolCallOutcome;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code agent_execution.tool_call}. */
@Entity
@Table(name = "tool_call", schema = "agent_execution")
class ToolCallJPA {

    @Id
    UUID id;

    @Column(name = "run_id", nullable = false)
    UUID runId;

    @Column(name = "attempt", nullable = false)
    int attempt;

    @Column(name = "call_id")
    String callId;

    @Column(name = "tool", nullable = false)
    String tool;

    @Column(name = "admitted_at", nullable = false)
    Instant admittedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", nullable = false)
    ToolCallDecision decision;

    @Column(name = "reason")
    String reason;

    @Column(name = "arguments_size", nullable = false)
    long argumentsSize;

    @Column(name = "arguments_sha256", nullable = false)
    String argumentsSha256;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome")
    ToolCallOutcome outcome;

    @Column(name = "duration_ms")
    Long durationMs;

    @Column(name = "result_size")
    Long resultSize;

    @Column(name = "result_sha256")
    String resultSha256;
}
