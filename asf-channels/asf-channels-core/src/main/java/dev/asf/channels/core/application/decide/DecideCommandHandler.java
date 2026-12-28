package dev.asf.channels.core.application.decide;

import dev.asf.channels.core.domain.port.Contacts;
import dev.asf.channels.core.domain.port.NoticeRepository;
import dev.asf.governance.api.GateDecisions;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class DecideCommandHandler extends DomainCommandHandler<DecideCommand> {

    private final Contacts contacts;
    private final GateDecisions gates;
    private final NoticeRepository notices;
    private final Clock clock;

    public DecideCommandHandler(Contacts contacts, GateDecisions gates, NoticeRepository notices, Clock clock) {
        this.contacts = contacts;
        this.gates = gates;
        this.notices = notices;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(DecideCommand command) {
        var contact = contacts.ofAccount(command.account()).orElse(null);
        if (contact == null) {
            return DomainCommandResponse.failResponse("This account is not known to the factory.");
        }
        var outcome = command.approve()
                ? gates.approve(command.gateId(), contact.user(), command.role(), command.digest())
                : gates.requestChanges(
                        command.gateId(), contact.user(), command.role(), command.digest(), command.comment());
        // Also after a refusal: the message that the person decided from may be out of date.
        notices.wake(command.gateId(), clock.instant());
        return outcome.recorded()
                ? DomainCommandResponse.successResponse(command.gateId())
                : DomainCommandResponse.failResponse(outcome.refusal());
    }
}
