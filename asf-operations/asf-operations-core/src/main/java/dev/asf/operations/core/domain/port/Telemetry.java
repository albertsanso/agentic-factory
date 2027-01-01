package dev.asf.operations.core.domain.port;

import dev.asf.operations.core.TelemetryRefused;
import dev.asf.operations.core.TelemetryUnavailable;
import java.time.Instant;
import java.util.List;

/** The server that measures what runs in production. */
public interface Telemetry {

    /**
     * The values of a query from {@code from} to {@code to}, one a minute where there is one. Throws
     * {@link TelemetryUnavailable} if asking again can help, and {@link TelemetryRefused} if it cannot.
     */
    List<Double> samples(String query, Instant from, Instant to);
}
