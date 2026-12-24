package dev.asf.projectworkflow.core.application.changeproject;

import dev.asf.projectworkflow.core.ProposedProject;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Gives a project other settings, all at once. {@code revision} is that of the project which the actor has read. It
 * fails with a {@code ProjectRefusal}, and succeeds with the key. */
public class ChangeProjectCommand extends DomainCommand {

    private final String key;
    private final int revision;
    private final ProposedProject proposed;
    private final String actor;

    public ChangeProjectCommand(String key, int revision, ProposedProject proposed, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
        this.revision = revision;
        this.proposed = proposed;
        this.actor = actor;
    }

    public String key() {
        return key;
    }

    public int revision() {
        return revision;
    }

    public ProposedProject proposed() {
        return proposed;
    }

    public String actor() {
        return actor;
    }
}
