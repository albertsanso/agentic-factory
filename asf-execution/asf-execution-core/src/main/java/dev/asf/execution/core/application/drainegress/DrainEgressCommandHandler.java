package dev.asf.execution.core.application.drainegress;

import dev.asf.execution.core.SandboxService;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class DrainEgressCommandHandler extends DomainCommandHandler<DrainEgressCommand> {

    private final SandboxService sandboxes;

    public DrainEgressCommandHandler(SandboxService sandboxes) {
        this.sandboxes = sandboxes;
    }

    @Override
    public DomainCommandResponse handle(DrainEgressCommand command) {
        return DomainCommandResponse.successResponse(sandboxes.egress(command.key()));
    }
}
