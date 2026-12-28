package dev.asf.preview.core.application.claimpreview;

import dev.asf.preview.core.domain.port.PreviewRepository;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ClaimPreviewCommandHandler extends DomainCommandHandler<ClaimPreviewCommand> {

    private final PreviewRepository previews;
    private final Clock clock;
    private final Duration lease;

    public ClaimPreviewCommandHandler(PreviewRepository previews, Clock clock, Duration lease) {
        this.previews = previews;
        this.clock = clock;
        this.lease = lease;
    }

    @Override
    public DomainCommandResponse handle(ClaimPreviewCommand command) {
        return previews.claim(clock.instant(), lease)
                .map(DomainCommandResponse::successResponse)
                .orElseGet(() -> DomainCommandResponse.failResponse(null));
    }
}
