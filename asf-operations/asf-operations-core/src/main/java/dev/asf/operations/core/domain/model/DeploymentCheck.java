package dev.asf.operations.core.domain.model;

import dev.asf.operations.core.domain.event.DeploymentRegressedEvent;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: the check of one deployment to production, whose ID it has. It is decided once. {@code reason} says
 * why it is unknown.
 */
public class DeploymentCheck extends Entity {

    private final UUID id;
    private final String repository;
    private final String commit;
    private final Instant deployedAt;
    private CheckState state;
    private List<SignalResult> signals;
    private String reason;
    private Instant decidedAt;

    private DeploymentCheck(
            UUID id, String repository, String commit, Instant deployedAt, CheckState state,
            List<SignalResult> signals, String reason, Instant decidedAt) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.commit = Objects.requireNonNull(commit, "commit must not be null");
        this.deployedAt = Objects.requireNonNull(deployedAt, "deployedAt must not be null");
        this.state = state;
        this.signals = List.copyOf(signals);
        this.reason = reason;
        this.decidedAt = decidedAt;
    }

    public static DeploymentCheck open(UUID deployment, String repository, String commit, Instant deployedAt) {
        return new DeploymentCheck(
                deployment, repository, commit, deployedAt, CheckState.PENDING, List.of(), null, null);
    }

    /** A check loaded from storage: no events. */
    public static DeploymentCheck createExisting(
            UUID id, String repository, String commit, Instant deployedAt, CheckState state,
            List<SignalResult> signals, String reason, Instant decidedAt) {
        return new DeploymentCheck(id, repository, commit, deployedAt, state, signals, reason, decidedAt);
    }

    /** One regressed signal is a regression, and otherwise one unknown signal makes the check unknown. */
    public void compared(List<SignalResult> results, Instant now) {
        var regressed = results.stream().anyMatch(result -> result.state() == CheckState.REGRESSED);
        var unknown = results.stream().anyMatch(result -> result.state() == CheckState.UNKNOWN);
        signals = List.copyOf(results);
        if (regressed) {
            decide(CheckState.REGRESSED, null, now);
            publishEvent(new DeploymentRegressedEvent(this));
        } else if (unknown || results.isEmpty()) {
            decide(CheckState.UNKNOWN, "There were too few samples", now);
        } else {
            decide(CheckState.PASSED, null, now);
        }
    }

    public void unknown(String why, Instant now) {
        decide(CheckState.UNKNOWN, why, now);
    }

    /** A later deployment fell within its window, so that nothing can be told of it. */
    public void superseded(Instant now) {
        decide(CheckState.SUPERSEDED, null, now);
    }

    private void decide(CheckState decided, String why, Instant now) {
        if (state != CheckState.PENDING) {
            throw new IllegalStateException("The check is decided already");
        }
        state = decided;
        reason = why;
        decidedAt = now;
    }

    public UUID id() {
        return id;
    }

    public String repository() {
        return repository;
    }

    public String commit() {
        return commit;
    }

    public Instant deployedAt() {
        return deployedAt;
    }

    public CheckState state() {
        return state;
    }

    public List<SignalResult> signals() {
        return signals;
    }

    public String reason() {
        return reason;
    }

    public Instant decidedAt() {
        return decidedAt;
    }
}
