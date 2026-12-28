package dev.asf.channels.core.application.advancenotice;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Brings the messages of a claimed notice in line and gives up the claim. */
public class AdvanceNoticeCommand extends DomainCommand {

    private final UUID noticeId;

    public AdvanceNoticeCommand(UUID noticeId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.noticeId = noticeId;
    }

    public UUID noticeId() {
        return noticeId;
    }
}
