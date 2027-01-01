package dev.asf.operations.core;

import dev.asf.operations.core.domain.model.DeploymentCheck;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A check as people read it. */
public record CheckDetails(
        UUID id, String repository, String commit, Instant deployedAt, String state, String reason, Instant decidedAt,
        List<Measured> signals) {

    public CheckDetails {
        signals = List.copyOf(signals);
    }

    public record Measured(String name, Double before, Double after, String state) {}

    public static CheckDetails of(DeploymentCheck check) {
        return new CheckDetails(
                check.id(), check.repository(), check.commit(), check.deployedAt(), check.state().name(),
                check.reason(), check.decidedAt(),
                check.signals().stream()
                        .map(signal -> new Measured(
                                signal.name(), signal.before(), signal.after(), signal.state().name()))
                        .toList());
    }
}
