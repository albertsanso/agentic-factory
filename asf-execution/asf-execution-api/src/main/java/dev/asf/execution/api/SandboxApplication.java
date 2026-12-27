package dev.asf.execution.api;

import java.time.Duration;

/**
 * The application of a {@code PREVIEW} sandbox: the port that it listens on, on all addresses, and how long the sandbox
 * may live, which execution limits.
 */
public record SandboxApplication(int port, Duration lifetime) {

    public SandboxApplication {
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Not a port: " + port);
        }
        if (lifetime == null || lifetime.isNegative() || lifetime.isZero()) {
            throw new IllegalArgumentException("A sandbox needs a lifetime");
        }
    }
}
