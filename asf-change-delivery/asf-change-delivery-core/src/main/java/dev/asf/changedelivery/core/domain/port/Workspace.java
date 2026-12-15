package dev.asf.changedelivery.core.domain.port;

import java.time.Instant;

/** Builds the commit of a change and pushes it. */
public interface Workspace {

    /**
     * Pushes one commit with {@code patch} on {@code baseCommit} to {@code branch}, replacing what the branch
     * held, and returns its ID. The same arguments give the same commit. Nothing but this branch changes.
     */
    String push(
            Credential credential,
            String repository,
            String baseCommit,
            String patch,
            String branch,
            String message,
            Instant date);
}
