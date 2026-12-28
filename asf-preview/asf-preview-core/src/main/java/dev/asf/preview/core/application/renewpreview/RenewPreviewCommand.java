package dev.asf.preview.core.application.renewpreview;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Keeps the claim on a preview whose work takes long. */
public class RenewPreviewCommand extends DomainCommand {

    private final UUID previewId;

    public RenewPreviewCommand(UUID previewId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.previewId = previewId;
    }

    public UUID previewId() {
        return previewId;
    }
}
