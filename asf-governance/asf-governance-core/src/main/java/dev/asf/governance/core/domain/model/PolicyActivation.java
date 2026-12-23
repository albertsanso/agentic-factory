package dev.asf.governance.core.domain.model;

import dev.asf.governance.core.domain.event.PolicyActivatedEvent;
import java.time.Instant;
import java.util.Objects;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: one activation of a policy version. Activations are only added; the one with the highest
 * {@code sequence} says which version is active. Only the first one is the system's own.
 */
public class PolicyActivation extends Entity {

    /** Who activates the version of the first start. */
    public static final String SYSTEM = "system";

    private final int sequence;
    private final PolicyVersion version;
    private final PolicyVersion previous;
    private final String actor;
    private final Instant activatedAt;
    private final String reason;

    private PolicyActivation(
            int sequence,
            PolicyVersion version,
            PolicyVersion previous,
            String actor,
            Instant activatedAt,
            String reason) {
        this.sequence = sequence;
        this.version = Objects.requireNonNull(version, "version must not be null");
        this.previous = previous;
        this.actor = Objects.requireNonNull(actor, "actor must not be null");
        this.activatedAt = Objects.requireNonNull(activatedAt, "activatedAt must not be null");
        this.reason = Objects.requireNonNull(reason, "reason must not be null");
    }

    /** The activation of the first start, when there was none. */
    public static PolicyActivation initial(PolicyVersion version, Instant at) {
        return recorded(new PolicyActivation(
                1, version, null, SYSTEM, at, "The highest version when the system first started"));
    }

    /** The activation by a person that follows this one. */
    public PolicyActivation followedBy(PolicyVersion next, String person, String why, Instant at) {
        return recorded(new PolicyActivation(sequence + 1, next, version, person, at, why));
    }

    public static PolicyActivation createExisting(
            int sequence,
            PolicyVersion version,
            PolicyVersion previous,
            String actor,
            Instant activatedAt,
            String reason) {
        return new PolicyActivation(sequence, version, previous, actor, activatedAt, reason);
    }

    private static PolicyActivation recorded(PolicyActivation activation) {
        activation.publishEvent(PolicyActivatedEvent.of(
                activation.version.toString(),
                activation.previous == null ? null : activation.previous.toString(),
                activation.actor));
        return activation;
    }

    public int sequence() {
        return sequence;
    }

    public PolicyVersion version() {
        return version;
    }

    /** Null for the first activation. */
    public PolicyVersion previous() {
        return previous;
    }

    public String actor() {
        return actor;
    }

    public Instant activatedAt() {
        return activatedAt;
    }

    public String reason() {
        return reason;
    }
}
