package dev.asf.execution.core;

import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class CreateSandboxCommandHandler extends DomainCommandHandler<CreateSandboxCommand> {

    private final SandboxService sandboxes;

    public CreateSandboxCommandHandler(SandboxService sandboxes) {
        this.sandboxes = sandboxes;
    }

    @Override
    public DomainCommandResponse handle(CreateSandboxCommand command) {
        sandboxes.create(command.key(), command.repository(), command.start());
        return DomainCommandResponse.successResponse(command.key());
    }
}
