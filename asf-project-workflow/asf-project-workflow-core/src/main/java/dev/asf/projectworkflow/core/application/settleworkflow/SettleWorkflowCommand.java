package dev.asf.projectworkflow.core.application.settleworkflow;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Gives a project the version that waits for it, if nothing holds it and it fits. Repeating it changes nothing. */
public class SettleWorkflowCommand extends DomainCommand {

    private final String project;

    public SettleWorkflowCommand(String project) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
    }

    public String project() {
        return project;
    }
}
