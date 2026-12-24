package dev.asf.workmanagement.core.domain.port;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.CriterionCoverage;
import java.util.Map;

/** What covered the criteria of a requirement when a work item was done. */
public interface CoverageRepository {

    /** Keeps what was recorded first: a repeat changes nothing. */
    void record(WorkItemId workItemId, Map<String, CriterionCoverage> coverage);
}
