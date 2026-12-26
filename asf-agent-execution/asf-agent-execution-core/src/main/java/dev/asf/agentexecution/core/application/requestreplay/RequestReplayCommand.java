package dev.asf.agentexecution.core.application.requestreplay;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Asks for a replay of a run under the ID {@code replayId}. Fails with a {@code ReplayRejection}. */
public class RequestReplayCommand extends DomainCommand {

    private final RunId repeated;
    private final RunId replayId;
    private final String actor;

    public RequestReplayCommand(RunId repeated, RunId replayId, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repeated = repeated;
        this.replayId = replayId;
        this.actor = Objects.requireNonNull(actor, "actor must not be null");
    }

    public RunId repeated() {
        return repeated;
    }

    public RunId replayId() {
        return replayId;
    }

    public String actor() {
        return actor;
    }
}
