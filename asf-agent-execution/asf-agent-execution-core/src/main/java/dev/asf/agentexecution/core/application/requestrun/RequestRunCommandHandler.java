package dev.asf.agentexecution.core.application.requestrun;

import dev.asf.agentexecution.core.AgentCatalogue;
import dev.asf.agentexecution.core.domain.model.AgentPin;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.port.AgentPinRepository;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** The first run of a role in a work item decides which version of its agent every later run of it gets. */
public class RequestRunCommandHandler extends DomainCommandHandler<RequestRunCommand> {

    private final RunRepository repository;
    private final AgentPinRepository pins;
    private final AgentCatalogue agents;

    public RequestRunCommandHandler(RunRepository repository, AgentPinRepository pins, AgentCatalogue agents) {
        this.repository = repository;
        this.pins = pins;
        this.agents = agents;
    }

    @Override
    public DomainCommandResponse handle(RequestRunCommand command) {
        var task = command.task();
        var pin = pins.find(task.workItemId(), task.agentRole())
                .or(() -> agents.highest(task.agentRole())
                        .map(version -> new AgentPin(task.workItemId(), task.agentRole(), version)));
        if (pin.isEmpty()) {
            return DomainCommandResponse.failResponse(
                    "There is no version of the agent role '%s'".formatted(task.agentRole()));
        }
        pins.pin(pin.get(), held -> repository.insertIfAbsent(Run.createNew(command.runId(), task, held.version())));
        return DomainCommandResponse.successResponse(command.runId());
    }
}
