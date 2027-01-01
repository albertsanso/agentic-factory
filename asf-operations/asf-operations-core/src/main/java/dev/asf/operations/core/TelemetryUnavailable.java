package dev.asf.operations.core;

/** The telemetry could not be read now. */
public class TelemetryUnavailable extends RuntimeException {

    public TelemetryUnavailable(String message, Throwable cause) {
        super(message, cause);
    }
}
