package dev.asf.quality.core.application.removechecksandboxes;

import dev.asf.quality.core.SandboxCleanup;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RemoveCheckSandboxesCommandHandler extends DomainCommandHandler<RemoveCheckSandboxesCommand> {

    private final SandboxCleanup cleanup;

    public RemoveCheckSandboxesCommandHandler(SandboxCleanup cleanup) {
        this.cleanup = cleanup;
    }

    @Override
    public DomainCommandResponse handle(RemoveCheckSandboxesCommand command) {
        cleanup.removeDue();
        return DomainCommandResponse.successResponse(0);
    }
}
