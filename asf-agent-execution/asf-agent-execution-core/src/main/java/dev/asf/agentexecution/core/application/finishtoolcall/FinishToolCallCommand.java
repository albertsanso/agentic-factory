package dev.asf.agentexecution.core.application.finishtoolcall;

import dev.asf.agentexecution.core.domain.model.ContentDigest;
import dev.asf.agentexecution.core.domain.model.ToolCallOutcome;
import dev.asf.platform.kernel.RunId;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Reports how an admitted call ended. Repeating it has no effect. Fails if there is no such call of the run.
 * {@code digest} and {@code result} are null if the tool broke.
 */
public class FinishToolCallCommand extends DomainCommand {

    private final UUID toolCallId;
    private final RunId runId;
    private final ToolCallOutcome outcome;
    private final Duration duration;
    private final ContentDigest digest;
    private final String result;

    public FinishToolCallCommand(
            UUID toolCallId,
            RunId runId,
            ToolCallOutcome outcome,
            Duration duration,
            ContentDigest digest,
            String result) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.toolCallId = toolCallId;
        this.runId = runId;
        this.outcome = outcome;
        this.duration = duration;
        this.digest = digest;
        this.result = result;
    }

    public UUID toolCallId() {
        return toolCallId;
    }

    public RunId runId() {
        return runId;
    }

    public ToolCallOutcome outcome() {
        return outcome;
    }

    public Duration duration() {
        return duration;
    }

    public ContentDigest digest() {
        return digest;
    }

    public String result() {
        return result;
    }
}
