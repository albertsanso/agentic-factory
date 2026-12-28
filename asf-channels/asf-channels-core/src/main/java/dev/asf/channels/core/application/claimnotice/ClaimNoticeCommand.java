package dev.asf.channels.core.application.claimnotice;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Answers with the ID of a notice to look at, now held for the caller, or with null. */
public class ClaimNoticeCommand extends DomainCommand {

    public ClaimNoticeCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
