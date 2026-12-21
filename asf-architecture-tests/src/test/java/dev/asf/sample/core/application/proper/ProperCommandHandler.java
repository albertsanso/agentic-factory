package dev.asf.sample.core.application.proper;

import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Breaks no rule. */
public class ProperCommandHandler extends DomainCommandHandler<ProperCommand> {
    @Override
    public DomainCommandResponse handle(ProperCommand command) {
        return DomainCommandResponse.successResponse(null);
    }
}
