package dev.asf.governance.core.application.resumeautomaticmerging;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Lifts the stop of automatic merging, for a reason. Fails with a {@code MergeRefusal}. */
public class ResumeAutomaticMergingCommand extends DomainCommand {

    private final String reason;
    private final String actor;

    public ResumeAutomaticMergingCommand(String reason, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.reason = reason;
        this.actor = actor;
    }

    public String reason() {
        return reason;
    }

    public String actor() {
        return actor;
    }
}
