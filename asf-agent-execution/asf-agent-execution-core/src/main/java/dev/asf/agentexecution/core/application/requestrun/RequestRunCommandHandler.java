package dev.asf.agentexecution.core.application.requestrun;

import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RequestRunCommandHandler extends DomainCommandHandler<RequestRunCommand> {

    private final RunRepository repository;

    public RequestRunCommandHandler(RunRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(RequestRunCommand command) {
        repository.insertIfAbsent(Run.createNew(command.runId(), command.task()));
        return DomainCommandResponse.successResponse(command.runId());
    }
}
