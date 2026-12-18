package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.util.Optional;

/** Used by the tool gateway to find out for whom it acts. A grant holds no change content; the gateway fetches it once. */
public interface RunAccess {

    /** Empty if the token is unknown, or its claim has ended. */
    Optional<RunGrant> find(String token);

    /**
     * Records that the sandbox of this claim exists, so its changes are collected when the run succeeds.
     * Returns false if the claim has ended.
     */
    boolean openWorkspace(RunId runId, int attempt);

    /**
     * The change set that the attempt starts from, fetched with the token of that attempt, or empty if it starts
     * from the repository alone. Only the call that opens the sandbox needs it.
     *
     * @throws RunNotHeldException if the token is not a live token of this attempt of this run
     */
    Optional<CodeChange> startingChange(String token, RunId runId, int attempt);
}
