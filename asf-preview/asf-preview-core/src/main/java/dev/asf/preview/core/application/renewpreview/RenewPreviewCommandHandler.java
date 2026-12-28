package dev.asf.preview.core.application.renewpreview;

import dev.asf.preview.core.domain.port.PreviewRepository;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RenewPreviewCommandHandler extends DomainCommandHandler<RenewPreviewCommand> {

    private final PreviewRepository previews;
    private final Clock clock;
    private final Duration lease;

    public RenewPreviewCommandHandler(PreviewRepository previews, Clock clock, Duration lease) {
        this.previews = previews;
        this.clock = clock;
        this.lease = lease;
    }

    @Override
    public DomainCommandResponse handle(RenewPreviewCommand command) {
        previews.renew(command.previewId(), clock.instant().plus(lease));
        return DomainCommandResponse.successResponse(command.previewId());
    }
}
