package dev.asf.platform.security;

import java.util.Arrays;
import java.util.Optional;

/** The processes of the factory. A fixed set, so that a new key file cannot invent a service. */
public enum ServiceName {
    CONTROL_PLANE("control-plane"),
    LLM_GATEWAY("llm-gateway"),
    TOOL_GATEWAY("tool-gateway"),
    AGENT_WORKER("agent-worker"),
    EXECUTION("execution");

    private final String id;

    ServiceName(String id) {
        this.id = id;
    }

    /** How the service is written in tokens and in the names of key files. */
    public String id() {
        return id;
    }

    public static Optional<ServiceName> of(String id) {
        return Arrays.stream(values()).filter(service -> service.id.equals(id)).findFirst();
    }

    @Override
    public String toString() {
        return id;
    }
}
