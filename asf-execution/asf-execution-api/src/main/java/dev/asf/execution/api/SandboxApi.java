package dev.asf.execution.api;

import java.util.List;
import java.util.Optional;

/** All methods throw {@link SandboxException}. */
public interface SandboxApi {

    /** Starts an isolated container with a checkout of the repository. Replaces a sandbox with the same ID. */
    void create(SandboxSpec spec);

    CommandResult run(SandboxId id, Command command);

    /**
     * The files that the merge of a new sandbox left in conflict, sorted; empty if it was clean. Only meaningful before
     * anything else touches the index, so before {@link #changes}.
     */
    default List<String> conflicts(SandboxId id) {
        throw new UnsupportedOperationException();
    }

    /** Everything that differs from the base commit, or empty if the sandbox no longer exists. */
    Optional<ChangeSet> changes(SandboxId id);

    /**
     * The requests that left the sandbox through its proxy and were not returned with a command, for example from a
     * process that outlives its command. Each request is returned once; empty if the sandbox does not exist.
     */
    List<EgressRequest> egress(SandboxId id);

    /**
     * The content of a file inside the workspace, byte for byte, or empty if there is no such file. {@code path} is
     * relative to the repository. A file that is larger than the largest change is rejected.
     */
    default Optional<byte[]> readFile(SandboxId id, String path) {
        throw new UnsupportedOperationException();
    }

    /**
     * Starts the application of a {@code PREVIEW} sandbox in the background, and waits until it answers, ends or has
     * had its time.
     */
    default ApplicationStarted startApplication(SandboxId id, ApplicationStart start) {
        throw new UnsupportedOperationException();
    }

    /**
     * Passes one request to the application of a {@code PREVIEW} sandbox. The request is made once: it is never
     * repeated, as it may have changed something.
     */
    default ApplicationResponse request(SandboxId id, ApplicationRequest request) {
        throw new UnsupportedOperationException();
    }

    void destroy(SandboxId id);

    /** The names of the repositories that a sandbox can be created for, sorted. Never their URLs. */
    List<String> repositories();
}
