package dev.asf.projectworkflow.core.application.deleteprojectdraft;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Removes the draft with this key, if there is one. */
public class DeleteProjectDraftCommand extends DomainCommand {

    private final String key;

    public DeleteProjectDraftCommand(String key) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
    }

    public String key() {
        return key;
    }
}
