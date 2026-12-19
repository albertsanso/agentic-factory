package dev.asf.agentexecution.persistence.modelcall;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Row of {@code agent_execution.model_call}. */
@Entity
@Table(name = "model_call", schema = "agent_execution")
class ModelCallJPA {

    @Id
    UUID id;

    @Column(name = "run_id", nullable = false)
    UUID runId;

    @Column(name = "answered_at", nullable = false)
    Instant answeredAt;
}
