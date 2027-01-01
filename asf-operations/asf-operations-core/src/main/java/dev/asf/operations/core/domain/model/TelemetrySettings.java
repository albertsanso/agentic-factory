package dev.asf.operations.core.domain.model;

import java.time.Duration;
import java.util.List;

/** How the deployments of a repository are checked: {@code window} on each side, without {@code settle} after. */
public record TelemetrySettings(Duration window, Duration settle, List<Signal> signals) {

    public TelemetrySettings {
        signals = List.copyOf(signals);
    }
}
