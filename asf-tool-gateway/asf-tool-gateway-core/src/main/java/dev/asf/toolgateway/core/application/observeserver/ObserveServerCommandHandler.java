package dev.asf.toolgateway.core.application.observeserver;

import dev.asf.toolgateway.core.ExternalToolWatch;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ObserveServerCommandHandler extends DomainCommandHandler<ObserveServerCommand> {

    private final ExternalToolWatch watch;

    public ObserveServerCommandHandler(ExternalToolWatch watch) {
        this.watch = watch;
    }

    @Override
    public DomainCommandResponse handle(ObserveServerCommand command) {
        watch.observe(command.server());
        return DomainCommandResponse.successResponse(null);
    }
}
