package dev.asf.agentexecution.core.application.stopreplay;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Stops a replay that is waiting or running. Fails with a {@code ReplayRejection}. */
public class StopReplayCommand extends DomainCommand {

    private final RunId runId;
    private final String actor;

    public StopReplayCommand(RunId runId, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
        this.actor = Objects.requireNonNull(actor, "actor must not be null");
    }

    public RunId runId() {
        return runId;
    }

    public String actor() {
        return actor;
    }
}
