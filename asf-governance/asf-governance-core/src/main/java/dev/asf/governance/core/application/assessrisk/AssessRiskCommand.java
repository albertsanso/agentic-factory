package dev.asf.governance.core.application.assessrisk;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Assesses the change of a work item after a run succeeded, by the active policy, and answers with the
 * {@code RiskAssessment}. Once a run has an assessment, it keeps it.
 */
public class AssessRiskCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final RunId runId;

    public AssessRiskCommand(WorkItemId workItemId, RunId runId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.runId = runId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public RunId runId() {
        return runId;
    }
}
