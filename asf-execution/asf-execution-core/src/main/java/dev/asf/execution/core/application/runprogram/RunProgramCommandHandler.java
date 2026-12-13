package dev.asf.execution.core.application.runprogram;

import dev.asf.execution.core.SandboxService;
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
