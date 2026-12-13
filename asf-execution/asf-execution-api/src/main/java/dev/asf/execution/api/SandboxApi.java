package dev.asf.execution.api;

import java.util.List;
import java.util.Optional;

/** All methods throw {@link SandboxException}. */
public interface SandboxApi {

    /** Starts an isolated container with a checkout of the repository. Replaces a sandbox with the same ID. */
    void create(SandboxSpec spec);

    CommandResult run(SandboxId id, Command command);

    /** Everything that differs from the base commit, or empty if the sandbox no longer exists. */
    Optional<ChangeSet> changes(SandboxId id);

    void destroy(SandboxId id);

    /** The names of the repositories that a sandbox can be created for, sorted. Never their URLs. */
    List<String> repositories();
}
