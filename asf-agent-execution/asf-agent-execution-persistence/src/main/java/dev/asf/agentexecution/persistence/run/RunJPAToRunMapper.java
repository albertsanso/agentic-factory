package dev.asf.agentexecution.persistence.run;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.RiskClaim;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.function.Function;
import org.springframework.stereotype.Component;

@Component
class RunJPAToRunMapper implements Function<RunJPA, Run> {

    @Override
    public Run apply(RunJPA jpa) {
        return jpa == null
                ? null
                : Run.createExisting(
                        new RunId(jpa.id),
                        new RunTask(
                                new WorkItemId(jpa.workItemId),
                                jpa.stage,
                                jpa.agentRole,
                                jpa.repository,
                                jpa.instructions),
                        AgentVersionNumber.parse(jpa.agentVersion),
                        jpa.status,
                        jpa.attempt,
                        jpa.leaseUntil,
                        jpa.tokenHash,
                        jpa.workspaceOpened,
                        result(jpa),
                        jpa.patch == null ? null : new RunChanges(jpa.baseCommit, jpa.patch),
                        jpa.requestedAt,
                        jpa.claimedAt);
    }

    private static RunOutcome result(RunJPA jpa) {
        return switch (jpa.status) {
            case QUEUED, RUNNING, CANCELLED -> null;
            case SUCCEEDED -> new RunOutcome.Succeeded(jpa.result, jpa.output, claim(jpa));
            case FAILED -> new RunOutcome.Failed(jpa.result);
            case DEFECTS_FOUND -> new RunOutcome.DefectsFound(jpa.result, jpa.output, claim(jpa));
        };
    }

    static RiskClaim claim(RunJPA jpa) {
        return jpa.riskTier == null ? null : new RiskClaim(new RiskTier(jpa.riskTier), jpa.riskReason);
    }
}
