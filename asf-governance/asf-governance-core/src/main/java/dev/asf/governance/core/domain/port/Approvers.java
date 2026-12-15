package dev.asf.governance.core.domain.port;

import java.util.Set;

/** Who may decide gates. */
public interface Approvers {

    /** The approver roles of this user; none for an unknown one. */
    Set<String> rolesOf(String user);
}
