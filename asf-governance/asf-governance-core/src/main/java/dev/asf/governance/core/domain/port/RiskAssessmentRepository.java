package dev.asf.governance.core.domain.port;

import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;

public interface RiskAssessmentRepository {

    Optional<RiskAssessment> find(RunId runId);

    /** Stores the assessment unless its run has one already, and returns the one that is stored. */
    RiskAssessment insertIfAbsent(RiskAssessment assessment);

    /** The latest assessment of a work item. */
    Optional<RiskAssessment> latest(WorkItemId workItemId);
}
