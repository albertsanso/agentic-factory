package dev.asf.agentexecution.core.application.openworkspace;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Records that the sandbox of a claim exists. Fails if the claim has ended. */
public class OpenWorkspaceCommand extends DomainCommand {

    private final RunId runId;
    private final int attempt;

    public OpenWorkspaceCommand(RunId runId, int attempt) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
        this.attempt = attempt;
    }

    public RunId runId() {
        return runId;
    }

    public int attempt() {
        return attempt;
    }
}
