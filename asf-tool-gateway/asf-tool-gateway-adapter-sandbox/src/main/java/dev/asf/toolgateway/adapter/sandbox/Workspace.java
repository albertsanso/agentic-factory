package dev.asf.toolgateway.adapter.sandbox;

import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunNotHeldException;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxMerge;
import dev.asf.execution.api.SandboxSpec;
import java.util.function.Supplier;

/**
 * Runs commands in the sandbox of a run, and creates that sandbox when the run first needs it: for its context
 * pack or for its first tool.
 */
public class Workspace {

    private final RunAccess runs;
    private final SandboxApi sandboxes;

    public Workspace(RunAccess runs, SandboxApi sandboxes) {
        this.runs = runs;
        this.sandboxes = sandboxes;
    }

    private ChangeSet start(RunGrant grant) {
        return grant.start() == null
                ? null
                : fetch(() -> runs.startingChange(grant.token(), grant.runId(), grant.attempt()))
                        .map(change -> new ChangeSet(change.baseCommit(), change.patch(), change.threeWay()))
                        .orElse(null);
    }

    /** The conflict that the run resolves is not content that is handed over: the sandbox merges again. */
    private SandboxMerge merge(RunGrant grant) {
        return grant.start() == null || !grant.start().merge()
                ? null
                : fetch(() -> runs.startingMerge(grant.token(), grant.runId(), grant.attempt()))
                        .map(merge -> new SandboxMerge(merge.ancestor(), merge.theirs()))
                        .orElseThrow(() -> new SandboxException(
                                Reason.REJECTED, "The control plane does not say what the run has to merge"));
    }

    private static <T> T fetch(Supplier<T> content) {
        try {
            return content.get();
        } catch (RunNotHeldException e) {
            throw new SandboxException(Reason.LOST, "The run has ended or moved to another worker");
        }
    }

    CommandResult run(RunGrant grant, Command command) {
        open(grant);
        return execute(grant, command);
    }

    /** Runs a command in the sandbox that {@link #open} ensured. */
    CommandResult execute(RunGrant grant, Command command) {
        return sandboxes.run(new SandboxId(grant.runId(), grant.attempt()), command);
    }

    /**
     * Creates the sandbox unless the grant says that the run has it. The grant does not change, so call this once
     * for each request, and then {@link #execute}.
     */
    void open(RunGrant grant) {
        var id = new SandboxId(grant.runId(), grant.attempt());
        // Only the first request creates it. A sandbox that disappears later took the agent's work with it, so
        // a fresh one must not silently take its place.
        if (!grant.workspaceOpened()) {
            // Fetched here and only here: the grant of every other call holds no content.
            sandboxes.create(new SandboxSpec(id, grant.repository(), start(grant), merge(grant)));
            if (!runs.openWorkspace(grant.runId(), grant.attempt())) {
                sandboxes.destroy(id);
                throw new SandboxException(Reason.LOST, "The run has ended or moved to another worker");
            }
        }
    }
}
