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
        jpa.tokenHash = run.tokenHash();
        jpa.workspaceOpened = run.workspaceOpened();
        switch (run.result()) {
            case null -> {}
            case RunOutcome.Succeeded(var summary, var output, var risk, _) -> {
                jpa.result = summary;
                jpa.output = output;
                claim(jpa, risk);
            }
            case RunOutcome.Failed(var reason) -> jpa.result = reason;
            case RunOutcome.DefectsFound(var summary, var findings, var risk, _) -> {
                jpa.result = summary;
                jpa.output = findings;
                claim(jpa, risk);
            }
        }
        if (run.changes() != null) {
            jpa.baseCommit = run.changes().baseCommit();
            jpa.patch = run.changes().patch();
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
