package dev.asf.agentexecution.core.application.requestproposal;

import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** No version is pinned: another proposal gets the version that is released then. */
public class RequestProposalCommandHandler extends DomainCommandHandler<RequestProposalCommand> {

    private final RunRepository runs;
    private final ReleasedVersions releases;

    public RequestProposalCommandHandler(RunRepository runs, ReleasedVersions releases) {
        this.runs = runs;
        this.releases = releases;
    }

    @Override
    public DomainCommandResponse handle(RequestProposalCommand command) {
        var task = command.task();
        var version = releases.latest(task.agentRole()).map(AgentRelease::version);
        if (version.isEmpty()) {
            return DomainCommandResponse.failResponse(
                    "There is no released version of the agent role '%s'".formatted(task.agentRole()));
        }
        runs.insertIfAbsent(Run.createProposal(command.runId(), task, version.get()));
        return DomainCommandResponse.successResponse(command.runId());
    }
}
