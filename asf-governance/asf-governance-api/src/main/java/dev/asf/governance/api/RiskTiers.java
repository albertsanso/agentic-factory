package dev.asf.governance.api;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.Map;

/** Read-only, for lists of work items. */
public interface RiskTiers {

    /** The tier of the latest assessment of each of these work items, in one lookup. One without any is missing. */
    Map<WorkItemId, RiskTier> of(Collection<WorkItemId> workItemIds);
}
