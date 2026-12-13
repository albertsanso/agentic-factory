package dev.asf.execution.core.application.destroysandbox;

import dev.asf.execution.core.SandboxService;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class DestroySandboxCommandHandler extends DomainCommandHandler<DestroySandboxCommand> {

    private final SandboxService sandboxes;

    public DestroySandboxCommandHandler(SandboxService sandboxes) {
        this.sandboxes = sandboxes;
    }

    @Override
    public DomainCommandResponse handle(DestroySandboxCommand command) {
        sandboxes.destroy(command.key());
        return DomainCommandResponse.successResponse(command.key());
    }
}
