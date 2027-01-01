package dev.asf.governance.core.application.stopautomaticmerging;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Stops all automatic merging. A second stop changes nothing. Fails with a {@code MergeRefusal}. */
public class StopAutomaticMergingCommand extends DomainCommand {

    private final String actor;

    public StopAutomaticMergingCommand(String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.actor = actor;
    }

    public String actor() {
        return actor;
    }
}
