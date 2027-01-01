package dev.asf.operations.core.domain.port;

import dev.asf.operations.core.domain.model.TelemetrySettings;
import java.util.Optional;
import java.util.Set;

/** The repositories that name signals. */
public interface TelemetryTargets {

    Optional<TelemetrySettings> find(String repository);

    /** The names of all configured repositories, with signals or without. */
    Set<String> repositories();
}
