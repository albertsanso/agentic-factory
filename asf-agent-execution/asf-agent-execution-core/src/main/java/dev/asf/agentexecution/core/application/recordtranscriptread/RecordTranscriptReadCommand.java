package dev.asf.agentexecution.core.application.recordtranscriptread;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Records that somebody reads the transcript of a run. Fails if there is no such run. */
public class RecordTranscriptReadCommand extends DomainCommand {

    private final RunId runId;
    private final String actor;

    public RecordTranscriptReadCommand(RunId runId, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
        this.actor = Objects.requireNonNull(actor, "actor must not be null");
    }

    public RunId runId() {
        return runId;
    }

    /** The authenticated reader. */
    public String actor() {
        return actor;
    }
}
