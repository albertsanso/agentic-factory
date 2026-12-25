package dev.asf.agentexecution.persistence.agentpin;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/** Row of {@code agent_execution.agent_pin}. */
@Entity
@Table(name = "agent_pin", schema = "agent_execution")
class AgentPinJPA {

    @EmbeddedId
    AgentPinKey key;

    @Column(name = "version", nullable = false)
    String version;

    @Column(name = "canary")
    UUID canary;
}
