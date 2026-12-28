package dev.asf.channels.core.application.claimnotice;

import dev.asf.channels.core.domain.port.NoticeRepository;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ClaimNoticeCommandHandler extends DomainCommandHandler<ClaimNoticeCommand> {

    private final NoticeRepository notices;
    private final Duration lease;
    private final Clock clock;

    public ClaimNoticeCommandHandler(NoticeRepository notices, Duration lease, Clock clock) {
        this.notices = notices;
        this.lease = lease;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ClaimNoticeCommand command) {
        return DomainCommandResponse.successResponse(notices.claim(clock.instant(), lease).orElse(null));
    }
}
