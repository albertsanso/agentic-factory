package dev.asf.changedelivery.github;

import dev.asf.changedelivery.core.domain.port.Credential;
import java.time.Instant;
import java.util.Objects;

/** An installation token for one repository. It never appears in {@code toString}, so no log line can hold it. */
public final class GitHubCredential implements Credential {

    private final String token;
    private final Instant expiresAt;

    public GitHubCredential(String token, Instant expiresAt) {
        this.token = Objects.requireNonNull(token, "token must not be null");
        this.expiresAt = expiresAt;
    }

    String token() {
        return token;
    }

    /** When GitHub lets the token expire, or null if it did not say. */
    public Instant expiresAt() {
        return expiresAt;
    }

    @Override
    public String toString() {
        return "GitHubCredential[redacted]";
    }
}
