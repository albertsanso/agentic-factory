package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.util.Optional;

/** Used by the tool gateway to find out for whom it acts. */
public interface RunAccess {

    /** Empty if the token is unknown, or its claim has ended. */
    Optional<RunGrant> find(String token);

    /**
     * Records that the sandbox of this claim exists, so its changes are collected when the run succeeds.
     * Returns false if the claim has ended.
     */
    boolean openWorkspace(RunId runId, int attempt);
}
