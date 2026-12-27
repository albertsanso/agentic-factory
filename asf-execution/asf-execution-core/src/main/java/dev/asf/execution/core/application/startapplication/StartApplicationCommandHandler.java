package dev.asf.execution.core.application.startapplication;

import dev.asf.execution.core.ApplicationService;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class StartApplicationCommandHandler extends DomainCommandHandler<StartApplicationCommand> {

    private final ApplicationService applications;

    public StartApplicationCommandHandler(ApplicationService applications) {
        this.applications = applications;
    }

    @Override
    public DomainCommandResponse handle(StartApplicationCommand command) {
        return DomainCommandResponse.successResponse(applications.start(command.key(), command.start()));
    }
}
