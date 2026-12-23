package dev.asf.agentexecution.core.application.requestrun;

import dev.asf.agentexecution.core.domain.model.AgentPin;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.port.AgentPinRepository;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * The first run of a role in a work item gets the released version of its agent, and so does every later run of it
 * in that work item.
 */
public class RequestRunCommandHandler extends DomainCommandHandler<RequestRunCommand> {

    private final RunRepository repository;
    private final AgentPinRepository pins;
    private final ReleasedVersions releases;

    public RequestRunCommandHandler(RunRepository repository, AgentPinRepository pins, ReleasedVersions releases) {
        this.repository = repository;
        this.pins = pins;
        this.releases = releases;
    }

    @Override
    public DomainCommandResponse handle(RequestRunCommand command) {
        var task = command.task();
        var pin = pins.find(task.workItemId(), task.agentRole())
                .or(() -> releases.latest(task.agentRole())
                        .map(release -> new AgentPin(task.workItemId(), task.agentRole(), release.version())));
        if (pin.isEmpty()) {
            return DomainCommandResponse.failResponse(
                    "There is no released version of the agent role '%s'".formatted(task.agentRole()));
        }
        pins.pin(pin.get(), held -> repository.insertIfAbsent(Run.createNew(command.runId(), task, held.version())));
        return DomainCommandResponse.successResponse(command.runId());
    }
}
