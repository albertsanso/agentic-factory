package dev.asf.agentexecution.rest;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.ChangeReference;
import dev.asf.agentexecution.api.ExternalToolGrant;
import dev.asf.agentexecution.api.ReportType;
import dev.asf.agentexecution.api.RiskClaim;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.agentexecution.api.ToolRule;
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
                        task.workItemId(),
                        task.stage(),
                        task.agentRole(),
                        task.repository(),
                        task.instructions(),
                        claim.prompt(),
                        task.planTask(),
                        null),
                claim.previous().stream()
                        .map(report -> new StageOutput(
                                report.stage(), report.agentRole(), report.output(), report.defectsFound()))
                        .toList(),
                claim.lease(),
                new ReportType(claim.report().type(), claim.report().version(), claim.report().schema()));
    }

    /** Null if the worker claimed nothing. */
    static dev.asf.agentexecution.core.domain.model.RiskClaim riskClaim(RiskClaim claim) {
        return claim == null
                ? null
                : new dev.asf.agentexecution.core.domain.model.RiskClaim(claim.tier(), claim.reason());
    }

    static RunGrant runGrant(TokenGrant grant) {
        var start = grant.start();
        return new RunGrant(
                grant.runId(),
                grant.attempt(),
                grant.agentRole(),
                grant.repository(),
                start == null ? null : new ChangeReference(start.baseCommit(), start.sha256(), start.threeWay(), start.merge()),
                grant.workspaceOpened(),
                grant.tools(),
                grant.callLimit(),
                grant.rules().stream()
                        .map(rule -> new ToolRule(rule.tool(), rule.argument(), rule.deny()))
                        .toList(),
                grant.contextTokens(),
                null,
                grant.externalTools().stream()
                        .map(offer -> new ExternalToolGrant(offer.name(), offer.digest(), offer.withheld()))
                        .toList());
    }
}
