package dev.asf.quality.api;

import dev.asf.platform.kernel.WorkItemId;
import java.util.List;

/** What the latest verification of each stage found, for gates and pull requests. */
public interface VerificationRecords {

    /** In the order in which the stages were verified. */
    List<VerificationRecord> latest(WorkItemId workItemId);
}
