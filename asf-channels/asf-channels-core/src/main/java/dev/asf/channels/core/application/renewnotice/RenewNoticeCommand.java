package dev.asf.channels.core.application.renewnotice;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The caller still works on the notice. */
public class RenewNoticeCommand extends DomainCommand {

    private final UUID noticeId;

    public RenewNoticeCommand(UUID noticeId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.noticeId = noticeId;
    }

    public UUID noticeId() {
        return noticeId;
    }
}
