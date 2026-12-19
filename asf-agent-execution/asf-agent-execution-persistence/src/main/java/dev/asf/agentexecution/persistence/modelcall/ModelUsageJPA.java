package dev.asf.agentexecution.persistence.modelcall;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.UUID;

/** Row of {@code agent_execution.model_usage}. */
@Entity
@Table(name = "model_usage", schema = "agent_execution")
@IdClass(ModelUsageJPA.Key.class)
class ModelUsageJPA {

    record Key(UUID callId, int position) implements Serializable {}

    @Id
    @Column(name = "call_id")
    UUID callId;

    @Id
    @Column(name = "position")
    int position;

    @Column(name = "model", nullable = false)
    String model;

    @Column(name = "input_tokens", nullable = false)
    long inputTokens;

    @Column(name = "cache_write_5m_tokens", nullable = false)
    long cacheWrite5mTokens;

    @Column(name = "cache_write_1h_tokens", nullable = false)
    long cacheWrite1hTokens;

    @Column(name = "cache_read_tokens", nullable = false)
    long cacheReadTokens;

    @Column(name = "output_tokens", nullable = false)
    long outputTokens;

    @Column(name = "cost_usd")
    BigDecimal costUsd;
}
