package dev.asf.agentexecution.core.application.openworkspace;

import dev.asf.agentexecution.core.domain.port.RunRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class OpenWorkspaceCommandHandler extends DomainCommandHandler<OpenWorkspaceCommand> {

    private final RunRepository repository;

    public OpenWorkspaceCommandHandler(RunRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(OpenWorkspaceCommand command) {
        return repository.update(command.runId(), run -> run.openWorkspace(command.attempt()))
                ? DomainCommandResponse.successResponse(command.runId())
                : DomainCommandResponse.failResponse("The claim has ended");
    }
}
