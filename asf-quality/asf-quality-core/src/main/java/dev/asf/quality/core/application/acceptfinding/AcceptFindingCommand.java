package dev.asf.quality.core.application.acceptfinding;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** A person accepts a finding as a false positive. Fails with an {@code AcceptRejection}. */
public class AcceptFindingCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String fingerprint;
    private final String reason;
    private final String actor;

    public AcceptFindingCommand(WorkItemId workItemId, String fingerprint, String reason, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.fingerprint = fingerprint;
        this.reason = reason;
        this.actor = actor;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String fingerprint() {
        return fingerprint;
    }

    public String reason() {
        return reason;
    }

    public String actor() {
        return actor;
    }
}
