package dev.asf.sample.core.application.reaching;

import dev.asf.sample.core.application.proper.ProperCommand;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Uses another use case. */
public class ReachingCommandHandler extends DomainCommandHandler<ReachingCommand> {
    @Override
    public DomainCommandResponse handle(ReachingCommand command) {
        return DomainCommandResponse.successResponse(new ProperCommand());
    }
}
