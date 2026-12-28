package dev.asf.channels.core.application.renewnotice;

import dev.asf.channels.core.domain.port.NoticeRepository;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RenewNoticeCommandHandler extends DomainCommandHandler<RenewNoticeCommand> {

    private final NoticeRepository notices;
    private final Duration lease;
    private final Clock clock;

    public RenewNoticeCommandHandler(NoticeRepository notices, Duration lease, Clock clock) {
        this.notices = notices;
        this.lease = lease;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RenewNoticeCommand command) {
        notices.renew(command.noticeId(), clock.instant().plus(lease));
        return DomainCommandResponse.successResponse(command.noticeId());
    }
}
