package dev.asf.governance.core.domain.port;

import java.util.Set;

/** Who may decide gates. */
public interface Approvers {

    /** The approver roles of this user; none for an unknown one. */
    Set<String> rolesOf(String user);

    /** The login of this user on the platform that holds the repositories, or null if it is not known. */
    default String loginOf(String user) {
        return null;
    }
}
