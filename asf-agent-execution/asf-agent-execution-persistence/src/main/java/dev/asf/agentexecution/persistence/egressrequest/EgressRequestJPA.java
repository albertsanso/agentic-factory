package dev.asf.agentexecution.persistence.egressrequest;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code agent_execution.egress_request}. */
@Entity
@Table(name = "egress_request", schema = "agent_execution")
class EgressRequestJPA {

    @Id
    UUID id;

    @Column(name = "run_id", nullable = false)
    UUID runId;

    @Column(name = "attempt", nullable = false)
    int attempt;

    @Column(name = "sequence", nullable = false)
    long sequence;

    @Column(name = "tool_call_id")
    UUID toolCallId;

    @Column(name = "requested_at", nullable = false)
    Instant requestedAt;

    @Column(name = "host", nullable = false)
    String host;

    @Column(name = "port", nullable = false)
    int port;

    @Column(name = "decision", nullable = false)
    String decision;

    @Column(name = "reason", nullable = false)
    String reason;
}
