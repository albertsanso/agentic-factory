package dev.asf.preview.core.application.openvisit;

import dev.asf.preview.core.PreviewRejected;
import dev.asf.preview.core.Secrets;
import dev.asf.preview.core.domain.model.Visit;
import dev.asf.preview.core.domain.port.PreviewAddresses;
import dev.asf.preview.core.domain.port.PreviewRepository;
import dev.asf.preview.core.domain.port.VisitRepository;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class OpenVisitCommandHandler extends DomainCommandHandler<OpenVisitCommand> {

    static final Duration TICKET_LIFETIME = Duration.ofSeconds(60);

    private final PreviewRepository previews;
    private final VisitRepository visits;
    private final PreviewAddresses addresses;
    private final Clock clock;

    public OpenVisitCommandHandler(
            PreviewRepository previews, VisitRepository visits, PreviewAddresses addresses, Clock clock) {
        this.previews = previews;
        this.visits = visits;
        this.addresses = addresses;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(OpenVisitCommand command) {
        var id = command.workItemId();
        var address = previews.findLatest(id).flatMap(preview -> addresses.of(id));
        if (address.isEmpty()) {
            throw new PreviewRejected(PreviewRejected.Reason.NOT_FOUND, "No preview of this work item was started");
        }
        // Only after the preview: a token and a session get the same answer about work that has none.
        if (command.session() == null) {
            throw new PreviewRejected(
                    PreviewRejected.Reason.REFUSED,
                    "A preview is opened from a session of the portal, not with an API token");
        }
        var ticket = Secrets.next();
        visits.create(
                Secrets.hash(ticket),
                new Visit(id, command.user(), command.session()),
                clock.instant().plus(TICKET_LIFETIME));
        return DomainCommandResponse.successResponse(address.get() + "/.asf-preview/enter?ticket=" + ticket);
    }
}
