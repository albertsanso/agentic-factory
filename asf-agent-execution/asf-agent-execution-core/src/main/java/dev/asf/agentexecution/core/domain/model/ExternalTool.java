package dev.asf.agentexecution.core.domain.model;

import dev.asf.agentexecution.core.domain.event.ExternalToolApprovedEvent;
import dev.asf.agentexecution.core.domain.event.ExternalToolWithdrawnEvent;
import dev.asf.agentexecution.core.domain.event.ExternalToolWithheldEvent;
import java.time.Instant;
import java.util.Objects;
import org.albertsanso.commons.model.Entity;

/**
 * A tool of an external server: the definition seen last, the one that was approved and whether that was withdrawn.
 * It is offered only while the approved definition is the one seen last and the approval stands. Only the latest
 * approval counts.
 */
public class ExternalTool extends Entity {

    private final String server;
    private final String name;
    private String seenDigest;
    private Instant seenAt;
    private ToolApproval approval;
    private ToolWithdrawal withdrawal;

    private ExternalTool(String server, String name, String seenDigest, Instant seenAt) {
        this.server = Objects.requireNonNull(server, "server must not be null");
        this.name = Objects.requireNonNull(name, "name must not be null");
        this.seenDigest = Objects.requireNonNull(seenDigest, "seenDigest must not be null");
        this.seenAt = Objects.requireNonNull(seenAt, "seenAt must not be null");
    }

    public static ExternalTool firstSeen(String server, String name, String digest, Instant at) {
        return new ExternalTool(server, name, digest, at);
    }

    /** {@code approval} and {@code withdrawal} may be null. */
    public static ExternalTool createExisting(
            String server,
            String name,
            String seenDigest,
            Instant seenAt,
            ToolApproval approval,
            ToolWithdrawal withdrawal) {
        var tool = new ExternalTool(server, name, seenDigest, seenAt);
        tool.approval = approval;
        tool.withdrawal = withdrawal;
        return tool;
    }

    /** The server gave this definition. Returns false if it is the one seen last, so that nothing changed. */
    public boolean seen(String digest, Instant at) {
        if (seenDigest.equals(digest)) {
            return false;
        }
        seenDigest = digest;
        seenAt = at;
        if (approval != null && withdrawal == null && !approval.digest().equals(digest)) {
            publishEvent(ExternalToolWithheldEvent.of(joinedName(), approval.digest(), digest));
        }
        return true;
    }

    /** Approves the definition that was seen last. */
    public void approve(String digest, String by, String reason, Instant at) {
        if (!seenDigest.equals(digest)) {
            throw new IllegalStateException("The server of %s gives another definition".formatted(joinedName()));
        }
        approval = new ToolApproval(digest, by, at, reason);
        withdrawal = null;
        publishEvent(ExternalToolApprovedEvent.of(joinedName(), digest, by));
    }

    /** Returns false if there is no approval that stands. */
    public boolean withdraw(String by, String reason, Instant at) {
        if (approval == null || withdrawal != null) {
            return false;
        }
        withdrawal = new ToolWithdrawal(by, at, reason);
        publishEvent(ExternalToolWithdrawnEvent.of(joinedName(), approval.digest(), by));
        return true;
    }

    public ExternalToolState state() {
        if (withdrawal != null) {
            return ExternalToolState.WITHDRAWN;
        }
        if (approval == null) {
            return ExternalToolState.WAITING;
        }
        return approval.digest().equals(seenDigest) ? ExternalToolState.OFFERED : ExternalToolState.CHANGED;
    }

    public String server() {
        return server;
    }

    /** The name that the server has for it. */
    public String name() {
        return name;
    }

    /** The name that agents, records and the API know it by. */
    public String joinedName() {
        return server + "__" + name;
    }

    public String seenDigest() {
        return seenDigest;
    }

    /** When the definition seen last was first seen. */
    public Instant seenAt() {
        return seenAt;
    }

    /** Null if nobody approved it. */
    public ToolApproval approval() {
        return approval;
    }

    /** Null unless the latest approval was withdrawn. */
    public ToolWithdrawal withdrawal() {
        return withdrawal;
    }
}
