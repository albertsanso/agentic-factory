package dev.asf.agentexecution.core.application.requesttrial;

import dev.asf.agentexecution.core.RunArtifacts;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.platform.kernel.Patch;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * The run starts from an imported change that holds the commit and no patch, so that every trial of a task starts
 * from the same state.
 */
public class RequestTrialCommandHandler extends DomainCommandHandler<RequestTrialCommand> {

    private final AgentVersionRepository versions;
    private final RunRepository runs;
    private final RunArtifacts artifacts;

    public RequestTrialCommandHandler(
            AgentVersionRepository versions, RunRepository runs, RunArtifacts artifacts) {
        this.versions = versions;
        this.runs = runs;
        this.artifacts = artifacts;
    }

    @Override
    public DomainCommandResponse handle(RequestTrialCommand command) {
        var task = command.task();
        var number = AgentVersionNumber.parse(command.version());
        if (versions.find(task.agentRole(), number).isEmpty()) {
            return DomainCommandResponse.failResponse(
                    "There is no published version %s@%s".formatted(task.agentRole(), number));
        }
        artifacts.storeImportedChanges(
                task.workItemId(),
                command.runId().value(),
                new RunChanges(command.baseCommit(), Patch.of(new byte[0])));
        runs.insertIfAbsent(Run.createTrial(command.runId(), task, number));
        return DomainCommandResponse.successResponse(command.runId());
    }
}
