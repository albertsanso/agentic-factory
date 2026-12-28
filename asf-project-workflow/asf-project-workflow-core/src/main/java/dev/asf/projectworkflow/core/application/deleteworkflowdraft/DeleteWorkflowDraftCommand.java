package dev.asf.projectworkflow.core.application.deleteworkflowdraft;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Removes the draft of this workflow, if there is one. */
public class DeleteWorkflowDraftCommand extends DomainCommand {

    private final String name;

    public DeleteWorkflowDraftCommand(String name) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.name = name;
    }

    public String name() {
        return name;
    }
}
