package dev.asf.operations.core;

/** The server answered that it cannot give this, such as for a query that is wrong. */
public class TelemetryRefused extends RuntimeException {

    public TelemetryRefused(String message) {
        super(message);
    }
}
