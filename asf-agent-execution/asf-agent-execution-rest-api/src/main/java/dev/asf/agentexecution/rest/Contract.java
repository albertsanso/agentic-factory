package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.agentexecution.core.RunClaim;
import dev.asf.agentexecution.core.TokenGrant;

/** Translates answers of the domain to the published types that the clients read. */
final class Contract {

    private Contract() {}

    static ClaimedRun claimedRun(RunClaim claim) {
        var task = claim.task();
        return new ClaimedRun(
                claim.runId(),
                claim.attempt(),
                claim.token(),
                new AgentTask(
                        task.workItemId(), task.stage(), task.agentRole(), task.repository(), task.instructions()),
                claim.previous().stream()
                        .map(report -> new StageOutput(
                                report.stage(), report.agentRole(), report.output(), report.defectsFound()))
                        .toList(),
                claim.lease());
    }

    static RunGrant runGrant(TokenGrant grant) {
        var start = grant.start();
        return new RunGrant(
                grant.runId(),
                grant.attempt(),
                grant.agentRole(),
                grant.repository(),
                start == null ? null : new CodeChange(start.baseCommit(), start.patch()),
                grant.workspaceOpened());
    }
}
