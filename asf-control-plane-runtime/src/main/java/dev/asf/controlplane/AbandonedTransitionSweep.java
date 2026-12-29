package dev.asf.controlplane;

import dev.asf.orchestrator.dbos.AbandonedTransitions;
import dev.asf.platform.messaging.Lease;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Takes over, at an interval, the workflows that a lost replica left open. One replica at a time does it, or each would
 * count a takeover of its own.
 *
 * <p>At a fixed rate, so on a thread of its own, for the reason given at {@link ExhaustedRunSweep}. Not right after the
 * start, when DBOS recovers what this executor left open.
 */
@Component
class AbandonedTransitionSweep {

    static final String LEASE = "abandoned-transitions";

    private static final Duration HELD = Duration.ofMinutes(1);

    private final AbandonedTransitions transitions;
    private final Lease lease;

    AbandonedTransitionSweep(
            AbandonedTransitions transitions,
            Lease lease,
            @Value("${asf.transitions.sweep-interval}") Duration interval) {
        if (!interval.isPositive()) {
            throw new IllegalArgumentException("asf.transitions.sweep-interval must be above zero: " + interval);
        }
        this.transitions = transitions;
        this.lease = lease;
    }

    @Scheduled(
            fixedRateString = "${asf.transitions.sweep-interval}",
            initialDelayString = "${asf.transitions.sweep-interval}")
    void sweep() {
        if (lease.hold(LEASE, HELD)) {
            transitions.takeOver();
        }
    }
}
