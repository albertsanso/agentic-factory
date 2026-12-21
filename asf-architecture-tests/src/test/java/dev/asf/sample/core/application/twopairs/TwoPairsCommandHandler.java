package dev.asf.sample.core.application.twopairs;

import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Shares its package. */
public class TwoPairsCommandHandler extends DomainCommandHandler<TwoPairsCommand> {
    @Override
    public DomainCommandResponse handle(TwoPairsCommand command) {
        return DomainCommandResponse.successResponse(null);
    }
}
