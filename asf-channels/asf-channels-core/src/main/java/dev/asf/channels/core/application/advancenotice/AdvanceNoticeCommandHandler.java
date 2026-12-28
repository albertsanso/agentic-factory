package dev.asf.channels.core.application.advancenotice;

import dev.asf.channels.core.NoticeKeeper;
import dev.asf.channels.core.domain.port.NoticeRepository;
import java.time.Clock;
import java.time.Duration;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class AdvanceNoticeCommandHandler extends DomainCommandHandler<AdvanceNoticeCommand> {

    /** How soon a notice is looked at again: what it rests on changes without an event. */
    private static final Duration AGAIN = Duration.ofSeconds(5);

    private final NoticeKeeper keeper;
    private final NoticeRepository notices;
    private final Clock clock;

    public AdvanceNoticeCommandHandler(NoticeKeeper keeper, NoticeRepository notices, Clock clock) {
        this.keeper = keeper;
        this.notices = notices;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(AdvanceNoticeCommand command) {
        try {
            keeper.advance(command.noticeId());
        } finally {
            notices.release(command.noticeId(), clock.instant().plus(AGAIN));
        }
        return DomainCommandResponse.successResponse(command.noticeId());
    }
}
