package dev.asf.agentexecution.persistence.run;

import dev.asf.agentexecution.core.domain.model.RiskClaim;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import java.util.function.Function;
import org.springframework.stereotype.Component;

@Component
class RunToRunJPAMapper implements Function<Run, RunJPA> {

    @Override
    public RunJPA apply(Run run) {
        if (run == null) {
            return null;
        }
        var jpa = new RunJPA();
        jpa.id = run.id().value();
        jpa.workItemId = run.task().workItemId().value();
        jpa.stage = run.task().stage();
        jpa.agentRole = run.task().agentRole();
        jpa.agentVersion = run.agentVersion().toString();
        jpa.repository = run.task().repository();
        jpa.instructions = run.task().instructions();
        jpa.status = run.status();
        jpa.attempt = run.attempt();
        jpa.leaseUntil = run.leaseUntil();
        jpa.claimedAt = run.claimedAt();
        jpa.endedAt = run.endedAt();
        jpa.tokenHash = run.tokenHash();
        jpa.workspaceOpened = run.workspaceOpened();
        jpa.trial = run.trial();
        jpa.purpose = run.purpose();
        jpa.task = run.task().planTask();
        var start = run.task().start();
        if (start != null) {
            jpa.startCommit = start.baseCommit();
            jpa.startChange = start.changeSet();
            jpa.startSha256 = start.sha256();
            jpa.startMerge = start.merge();
            jpa.startThreeWay = start.threeWay();
        }
        jpa.replayOf = run.replayOf() == null ? null : run.replayOf().value();
        jpa.requestedBy = run.requestedBy();
        switch (run.result()) {
            case null -> {}
            case RunOutcome.Succeeded(var summary, var output, var risk, _) -> {
                jpa.result = summary;
                jpa.output = output;
                claim(jpa, risk);
            }
            case RunOutcome.Failed(var reason, var cause, var question) -> {
                jpa.result = reason;
                jpa.failureCause = cause;
                jpa.question = question;
            }
            case RunOutcome.DefectsFound(var summary, var findings, var risk, _) -> {
                jpa.result = summary;
                jpa.output = findings;
                claim(jpa, risk);
            }
        }
        return jpa;
    }

    private static void claim(RunJPA jpa, RiskClaim risk) {
        if (risk != null) {
            jpa.riskTier = risk.tier().level();
            jpa.riskReason = risk.reason();
        }
    }
}
