package dev.asf.agentexecution.persistence.agentversion;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.springframework.data.domain.Persistable;

/** Row of {@code agent_execution.agent_version}. */
@Entity
@Table(name = "agent_version", schema = "agent_execution")
class AgentVersionJPA implements Persistable<AgentVersionKey> {

    @EmbeddedId
    AgentVersionKey key;

    @Column(name = "model", nullable = false)
    String model;

    @Column(name = "effort", nullable = false)
    String effort;

    @Column(name = "prompt", nullable = false)
    String prompt;

    /** The tools, limit and rules as JSON. */
    @Column(name = "settings", nullable = false)
    String settings;

    @Column(name = "content_hash", nullable = false)
    String contentHash;

    @Column(name = "changes", nullable = false)
    String changes;

    @Column(name = "context_tokens", nullable = false)
    int contextTokens;

    @Override
    public AgentVersionKey getId() {
        return key;
    }

    /** Saving only ever inserts, so that a stored version cannot be overwritten. */
    @Override
    public boolean isNew() {
        return true;
    }
}
