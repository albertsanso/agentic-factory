package dev.asf.execution.core;

import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RunProgramCommandHandler extends DomainCommandHandler<RunProgramCommand> {

    private final SandboxService sandboxes;

    public RunProgramCommandHandler(SandboxService sandboxes) {
        this.sandboxes = sandboxes;
    }

    @Override
    public DomainCommandResponse handle(RunProgramCommand command) {
        return DomainCommandResponse.successResponse(sandboxes.run(command.key(), command.program()));
    }
}
