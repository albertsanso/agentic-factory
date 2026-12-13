package dev.asf.agentexecution.persistence;

import dev.asf.agentexecution.core.Run;
import dev.asf.agentexecution.core.RunChanges;
import dev.asf.agentexecution.core.RunOutcome;
import dev.asf.agentexecution.core.RunTask;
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
                        jpa.status,
                        jpa.attempt,
                        jpa.leaseUntil,
                        jpa.tokenHash,
                        jpa.workspaceOpened,
                        result(jpa),
                        jpa.patch == null ? null : new RunChanges(jpa.baseCommit, jpa.patch));
    }

    private static RunOutcome result(RunJPA jpa) {
        return switch (jpa.status) {
            case QUEUED, RUNNING -> null;
            case SUCCEEDED -> new RunOutcome.Succeeded(jpa.result, jpa.output);
            case FAILED -> new RunOutcome.Failed(jpa.result);
        };
    }
}
