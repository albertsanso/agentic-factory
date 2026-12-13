package dev.asf.execution.core.domain.port;

import java.nio.file.Path;

/** Runs outside the sandbox, so credentials for the repository never enter it. */
public interface SourceControl {

    /** Checks out {@code commit}, or the head if null, and returns the commit. */
    String checkout(String url, String commit, Path directory);
}
