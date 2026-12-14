package dev.asf.agentexecution.persistence.run;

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
        jpa.repository = run.task().repository();
        jpa.instructions = run.task().instructions();
        jpa.status = run.status();
        jpa.attempt = run.attempt();
        jpa.leaseUntil = run.leaseUntil();
        jpa.tokenHash = run.tokenHash();
        jpa.workspaceOpened = run.workspaceOpened();
        switch (run.result()) {
            case null -> {}
            case RunOutcome.Succeeded(var summary, var output) -> {
                jpa.result = summary;
                jpa.output = output;
            }
            case RunOutcome.Failed(var reason) -> jpa.result = reason;
            case RunOutcome.DefectsFound(var summary, var findings) -> {
                jpa.result = summary;
                jpa.output = findings;
            }
        }
        if (run.changes() != null) {
            jpa.baseCommit = run.changes().baseCommit();
            jpa.patch = run.changes().patch();
        }
        return jpa;
    }
}
