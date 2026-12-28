package dev.asf.preview.core.application.claimpreview;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Claims one preview that has something to do; answers with its ID, or without success. */
public class ClaimPreviewCommand extends DomainCommand {


    public ClaimPreviewCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
