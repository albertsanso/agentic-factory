package dev.asf.agentexecution.persistence.agentversion;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;

@Embeddable
record AgentVersionKey(@Column(name = "role") String role, @Column(name = "version") String version)
        implements Serializable {}
