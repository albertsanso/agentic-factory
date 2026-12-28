package dev.asf.preview.core.application.advancepreview;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Does what is due for a claimed preview: looks at its work, its time and its sandbox, removes what is over, and starts what is new. It can take many minutes. */
public class AdvancePreviewCommand extends DomainCommand {

    private final UUID previewId;

    public AdvancePreviewCommand(UUID previewId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.previewId = previewId;
    }

    public UUID previewId() {
        return previewId;
    }
}
