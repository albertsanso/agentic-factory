package dev.asf.platform.github;

import java.time.Instant;
import java.util.Objects;

/**
 * A token of the App for one repository. It never appears in {@code toString}, so no log line can hold it.
 * {@code expiresAt} is null if GitHub did not say.
 */
public record InstallationToken(String value, Instant expiresAt) {

    public InstallationToken {
        Objects.requireNonNull(value, "value must not be null");
    }

    @Override
    public String toString() {
        return "InstallationToken[redacted]";
    }
}
