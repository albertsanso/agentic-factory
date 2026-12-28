package dev.asf.execution.core.application.requestapplication;

import dev.asf.execution.core.ApplicationService;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RequestApplicationCommandHandler extends DomainCommandHandler<RequestApplicationCommand> {

    private final ApplicationService applications;

    public RequestApplicationCommandHandler(ApplicationService applications) {
        this.applications = applications;
    }

    @Override
    public DomainCommandResponse handle(RequestApplicationCommand command) {
        return DomainCommandResponse.successResponse(applications.request(command.key(), command.request()));
    }
}
