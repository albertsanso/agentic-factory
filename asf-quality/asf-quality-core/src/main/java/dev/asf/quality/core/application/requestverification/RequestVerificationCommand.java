package dev.asf.quality.core.application.requestverification;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.core.domain.model.Criteria;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Queues a verification; repeating it queues none. */
public class RequestVerificationCommand extends DomainCommand {

    private final UUID verificationId;
    private final WorkItemId workItemId;
    private final RunId runId;
    private final String stage;
    private final Criteria criteria;

    public RequestVerificationCommand(UUID verificationId, WorkItemId workItemId, RunId runId, String stage, Criteria criteria) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.verificationId = verificationId;
        this.workItemId = workItemId;
        this.runId = runId;
        this.stage = stage;
        this.criteria = criteria;
    }

    public UUID verificationId() {
        return verificationId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }

    public String stage() {
        return stage;
    }

    public Criteria criteria() {
        return criteria;
    }
}
