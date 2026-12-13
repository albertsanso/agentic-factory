package dev.asf.agentexecution.core.application.renewlease;

import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Fails if the claim has ended. */
public class RenewLeaseCommand extends DomainCommand {

    private final RunId runId;
    private final int attempt;

    public RenewLeaseCommand(RunId runId, int attempt) {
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
