package dev.asf.agentexecution.core.domain.model;

import dev.asf.agentexecution.core.domain.event.AgentVersionReleasedEvent;
import java.time.Instant;
import java.util.Objects;
import org.albertsanso.commons.model.Entity;

/**
 * One release of a version of a role. Releases are only added; the one with the highest {@code sequence} of a
 * role says which version new work gets. {@code releasedBy} is null for the release that the first publication
 * of a role makes; {@code evaluated} says whether the version had passed an evaluation.
 */
public class AgentRelease extends Entity {

    private final String role;
    private final int sequence;
    private final AgentVersionNumber version;
    private final String releasedBy;
    private final Instant releasedAt;
    private final String reason;
    private final boolean evaluated;

    private AgentRelease(
            String role,
            int sequence,
            AgentVersionNumber version,
            String releasedBy,
            Instant releasedAt,
            String reason,
            boolean evaluated) {
        this.role = Objects.requireNonNull(role, "role must not be null");
        this.sequence = sequence;
        this.version = Objects.requireNonNull(version, "version must not be null");
        this.releasedBy = releasedBy;
        this.releasedAt = Objects.requireNonNull(releasedAt, "releasedAt must not be null");
        this.reason = reason;
        this.evaluated = evaluated;
    }

    /** The release of a role that had none: no person decided it, so there is no event. */
    public static AgentRelease initial(String role, AgentVersionNumber version, Instant at) {
        return new AgentRelease(role, 1, version, null, at, null, false);
    }

    /** The release by a person that follows this one. */
    public AgentRelease followedBy(
            AgentVersionNumber next, String actor, String reason, boolean evaluated, Instant at) {
        Objects.requireNonNull(actor, "actor must not be null");
        var release = new AgentRelease(role, sequence + 1, next, actor, at, reason, evaluated);
        release.publishEvent(AgentVersionReleasedEvent.of(role, next.toString(), actor, evaluated));
        return release;
    }

    public static AgentRelease createExisting(
            String role,
            int sequence,
            AgentVersionNumber version,
            String releasedBy,
            Instant releasedAt,
            String reason,
            boolean evaluated) {
        return new AgentRelease(role, sequence, version, releasedBy, releasedAt, reason, evaluated);
    }

    public String role() {
        return role;
    }

    public int sequence() {
        return sequence;
    }

    public AgentVersionNumber version() {
        return version;
    }

    /** Null for the release that no person made. */
    public String releasedBy() {
        return releasedBy;
    }

    public Instant releasedAt() {
        return releasedAt;
    }

    /** Null if none was given. */
    public String reason() {
        return reason;
    }

    public boolean evaluated() {
        return evaluated;
    }
}
