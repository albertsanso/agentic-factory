package dev.asf.agentexecution.persistence.run;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.RiskClaim;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.agentexecution.core.domain.model.RunStart;
import dev.asf.agentexecution.core.domain.model.RunPurpose;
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
        if (jpa == null) {
            return null;
        }
        var run = Run.createExisting(
                        new RunId(jpa.id),
                        new RunTask(
                                new WorkItemId(jpa.workItemId),
                                jpa.stage,
                                jpa.agentRole,
                                jpa.repository,
                                jpa.instructions,
                                jpa.task,
                                start(jpa)),
                        AgentVersionNumber.parse(jpa.agentVersion),
                        jpa.status,
                        jpa.attempt,
                        jpa.leaseUntil,
                        jpa.tokenHash,
                        jpa.workspaceOpened,
                        result(jpa),
                        jpa.requestedAt,
                        jpa.claimedAt,
                        purpose(jpa),
                        jpa.endedAt);
        return jpa.replayOf == null
                ? run
                : Run.createExistingReplay(run, new RunId(jpa.replayOf), jpa.requestedBy);
    }

    private static RunPurpose purpose(RunJPA jpa) {
        return jpa.purpose != null ? jpa.purpose : jpa.trial ? RunPurpose.TRIAL : RunPurpose.WORK;
    }

    private static RunStart start(RunJPA jpa) {
        return jpa.startCommit == null
                ? null
                : new RunStart(
                        jpa.startCommit, jpa.startChange, jpa.startSha256, jpa.startMerge, jpa.startThreeWay);
    }

    private static RunOutcome result(RunJPA jpa) {
        return switch (jpa.status) {
            case QUEUED, RUNNING, CANCELLED -> null;
            case SUCCEEDED -> new RunOutcome.Succeeded(jpa.result, jpa.output, claim(jpa));
            case FAILED -> new RunOutcome.Failed(
                    jpa.result, jpa.failureCause, Boolean.TRUE.equals(jpa.question));
            case DEFECTS_FOUND -> new RunOutcome.DefectsFound(jpa.result, jpa.output, claim(jpa));
        };
    }

    static RiskClaim claim(RunJPA jpa) {
        return jpa.riskTier == null ? null : new RiskClaim(new RiskTier(jpa.riskTier), jpa.riskReason);
    }
}
