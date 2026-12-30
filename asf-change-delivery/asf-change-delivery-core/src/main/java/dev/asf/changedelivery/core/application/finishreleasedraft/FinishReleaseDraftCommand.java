package dev.asf.changedelivery.core.application.finishreleasedraft;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The run of a proposal ended; {@code failure} is null if it succeeded. One that drafted for no release is left alone. */
public class FinishReleaseDraftCommand extends DomainCommand {

    private final UUID draftId;
    private final String failure;

    public FinishReleaseDraftCommand(UUID draftId, String failure) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.draftId = draftId;
        this.failure = failure;
    }

    public UUID draftId() {
        return draftId;
    }

    public String failure() {
        return failure;
    }
}
