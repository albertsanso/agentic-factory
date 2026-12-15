package dev.asf.toolgateway.adapter.sandbox;

import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.execution.api.ChangeSet;
import dev.asf.execution.api.Command;
import dev.asf.execution.api.CommandResult;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;

/** Runs commands in the sandbox of a run, and creates that sandbox when the run uses its first tool. */
public class Workspace {

    private final RunAccess runs;
    private final SandboxApi sandboxes;

    public Workspace(RunAccess runs, SandboxApi sandboxes) {
        this.runs = runs;
        this.sandboxes = sandboxes;
    }

    CommandResult run(RunGrant grant, Command command) {
        var id = new SandboxId(grant.runId(), grant.attempt());
        // Only the first call creates it. A sandbox that disappears later took the agent's work with it, so
        // a fresh one must not silently take its place.
        if (!grant.workspaceOpened()) {
            var start = grant.start();
            sandboxes.create(new SandboxSpec(
                    id, grant.repository(), start == null ? null : new ChangeSet(start.baseCommit(), start.patch(), start.threeWay())));
            if (!runs.openWorkspace(grant.runId(), grant.attempt())) {
                sandboxes.destroy(id);
                throw new SandboxException(Reason.LOST, "The run has ended or moved to another worker");
            }
        }
        return sandboxes.run(id, command);
    }
}
