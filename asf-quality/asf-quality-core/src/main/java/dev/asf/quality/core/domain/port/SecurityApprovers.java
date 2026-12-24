package dev.asf.quality.core.domain.port;

import dev.asf.platform.kernel.WorkItemId;

/** Who may accept a finding, implemented by the runtime that knows its users. */
public interface SecurityApprovers {

    /** Whether the user holds the approver role {@code security} in the project of this work item. */
    boolean isSecurityApprover(String user, WorkItemId workItem);
}
