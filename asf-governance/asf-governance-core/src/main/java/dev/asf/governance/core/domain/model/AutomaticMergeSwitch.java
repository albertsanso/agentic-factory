package dev.asf.governance.core.domain.model;

import dev.asf.governance.core.domain.event.AutomaticMergingResumedEvent;
import dev.asf.governance.core.domain.event.AutomaticMergingStoppedEvent;
import java.time.Instant;
import java.util.Objects;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: one change of the switch that stops all automatic merging. Changes are only added; the one with the
 * highest {@code sequence} counts, and without one automatic merging runs. {@code reason} is null for a stop, which
 * must be easy.
 */
public class AutomaticMergeSwitch extends Entity {

    private final int sequence;
    private final boolean stopped;
    private final String actor;
    private final Instant switchedAt;
    private final String reason;

    private AutomaticMergeSwitch(int sequence, boolean stopped, String actor, Instant switchedAt, String reason) {
        this.sequence = sequence;
        this.stopped = stopped;
        this.actor = Objects.requireNonNull(actor, "actor must not be null");
        this.switchedAt = Objects.requireNonNull(switchedAt, "switchedAt must not be null");
        this.reason = reason;
    }

    /** {@code sequence} follows that of the last change, and is 1 for the first. */
    public static AutomaticMergeSwitch stop(int sequence, String actor, Instant at) {
        var change = new AutomaticMergeSwitch(sequence, true, actor, at, null);
        change.publishEvent(AutomaticMergingStoppedEvent.of(actor));
        return change;
    }

    /** The change that lifts this stop. */
    public AutomaticMergeSwitch lift(String person, String why, Instant at) {
        var change = new AutomaticMergeSwitch(
                sequence + 1, false, person, at, Objects.requireNonNull(why, "why must not be null"));
        change.publishEvent(AutomaticMergingResumedEvent.of(person));
        return change;
    }

    public static AutomaticMergeSwitch createExisting(
            int sequence, boolean stopped, String actor, Instant switchedAt, String reason) {
        return new AutomaticMergeSwitch(sequence, stopped, actor, switchedAt, reason);
    }

    public int sequence() {
        return sequence;
    }

    public boolean stopped() {
        return stopped;
    }

    public String actor() {
        return actor;
    }

    public Instant switchedAt() {
        return switchedAt;
    }

    public String reason() {
        return reason;
    }
}
