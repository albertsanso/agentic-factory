package dev.asf.projectworkflow.core.application.saveprojectdraft;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Keeps what somebody has entered for a project that does not exist yet. It fails with a {@code DraftRejection}. */
public class SaveProjectDraftCommand extends DomainCommand {

    private final String key;
    private final String content;
    private final String actor;

    public SaveProjectDraftCommand(String key, String content, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
        this.content = content;
        this.actor = actor;
    }

    public String key() {
        return key;
    }

    public String content() {
        return content;
    }

    public String actor() {
        return actor;
    }
}
