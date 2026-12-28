package dev.asf.preview.core.application.entervisit;

import dev.asf.preview.core.Secrets;
import dev.asf.preview.core.domain.port.VisitRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class EnterVisitCommandHandler extends DomainCommandHandler<EnterVisitCommand> {

    private final VisitRepository visits;
    private final Clock clock;

    public EnterVisitCommandHandler(VisitRepository visits, Clock clock) {
        this.visits = visits;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(EnterVisitCommand command) {
        var cookie = Secrets.next();
        return visits.enter(Secrets.hash(command.ticket()), command.workItemId(), Secrets.hash(cookie), clock.instant())
                ? DomainCommandResponse.successResponse(cookie)
                : DomainCommandResponse.failResponse(null);
    }
}
