package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.ExternalToolState;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** The configured servers and their tools, as people read them before they decide. */
public record ExternalToolList(List<Server> servers) {

    /** {@code lastContact} is null if the server never listed its tools, {@code problem} if the last look worked. */
    public record Server(String name, Instant lastContact, String problem, List<Tool> tools) {}

    /**
     * {@code state} is null for a tool that no look has shown yet, and {@code reason} is null if it is offered.
     * {@code approved} and {@code present} are the approved definition and the one seen last, each null without one.
     */
    public record Tool(String name, ExternalToolState state, String reason, Approved approved, Present present) {}

    public record Approved(
            Definition definition, String approvedBy, Instant approvedAt, String reason,
            String withdrawnBy, Instant withdrawnAt, String withdrawalReason) {}

    public record Present(Definition definition, Instant seenAt) {}

    /** {@code readOnlyHint} is null if the server does not say whether the tool only reads. */
    public record Definition(
            String digest, String description, Map<String, Object> inputSchema, Boolean readOnlyHint) {}
}
