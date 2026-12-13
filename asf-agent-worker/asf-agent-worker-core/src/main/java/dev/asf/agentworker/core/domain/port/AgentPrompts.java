package dev.asf.agentworker.core.domain.port;

import java.util.Optional;

public interface AgentPrompts {

    /** The system prompt of an agent role, or empty if the role is unknown. */
    Optional<String> forRole(String role);
}
