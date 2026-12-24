package dev.asf.projectworkflow.core.application.setupproject;

import dev.asf.projectworkflow.core.ProposedProject;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Sets up a project. It fails with a {@code ProjectRefusal}, and succeeds with the key. */
public class SetUpProjectCommand extends DomainCommand {

    private final String key;
    private final ProposedProject proposed;
    private final String actor;

    public SetUpProjectCommand(String key, ProposedProject proposed, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
        this.proposed = proposed;
        this.actor = actor;
    }

    public String key() {
        return key;
    }

    public ProposedProject proposed() {
        return proposed;
    }

    public String actor() {
        return actor;
    }
}
