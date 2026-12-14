package dev.asf.agentexecution.core.domain.event;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The run found defects in the work it checked. Other contexts see it as {@code DefectsFound}. */
public class DefectsFoundEvent extends DomainEvent {

    private final RunId runId;
    private final WorkItemId workItemId;
    private final String stage;
    private final String findings;

    private DefectsFoundEvent(RunId runId, WorkItemId workItemId, String stage, String findings) {
        super(ZonedDateTime.now(), runId.toString());
        this.runId = runId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.findings = findings;
    }

    public static DefectsFoundEvent of(RunId runId, WorkItemId workItemId, String stage, String findings) {
        return new DefectsFoundEvent(runId, workItemId, stage, findings);
    }

    public RunId runId() {
        return runId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public String findings() {
        return findings;
    }
}
