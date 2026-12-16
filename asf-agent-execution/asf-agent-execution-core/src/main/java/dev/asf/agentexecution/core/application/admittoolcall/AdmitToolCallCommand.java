package dev.asf.agentexecution.core.application.admittoolcall;

import dev.asf.agentexecution.core.domain.model.ContentDigest;
import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Asks whether a tool call may run, and records it. Answers with {@code ToolCallAdmission}; fails if there is no
 * such run. {@code callId} is null if the caller has none, {@code denialReason} unless the caller denies the call
 * itself, and {@code limit} is the number of calls that an attempt may make.
 */
public class AdmitToolCallCommand extends DomainCommand {

    private final RunId runId;
    private final int attempt;
    private final String callId;
    private final String tool;
    private final ContentDigest arguments;
    private final String denialReason;
    private final int limit;

    public AdmitToolCallCommand(
            RunId runId,
            int attempt,
            String callId,
            String tool,
            ContentDigest arguments,
            String denialReason,
            int limit) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
        this.attempt = attempt;
        this.callId = callId;
        this.tool = tool;
        this.arguments = arguments;
        this.denialReason = denialReason;
        this.limit = limit;
    }

    public RunId runId() {
        return runId;
    }

    public int attempt() {
        return attempt;
    }

    public String callId() {
        return callId;
    }

    public String tool() {
        return tool;
    }

    public ContentDigest arguments() {
        return arguments;
    }

    public String denialReason() {
        return denialReason;
    }

    public int limit() {
        return limit;
    }
}
