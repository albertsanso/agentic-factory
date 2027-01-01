package dev.asf.governance.core.domain.port;

import dev.asf.platform.kernel.WorkItemId;
import java.util.Set;

/** Who may decide about gates and policies. */
public interface Approvers {

    /** The role that decides about policies. Fixed: a setting for it would be a way around it. */
    String SECURITY = "security";

    /**
     * The approver roles of this user that count in the project of this work item, as the project is now; none for an
     * unknown user.
     */
    Set<String> rolesOf(String user, WorkItemId workItem);

    /** All approver roles of this user, for what concerns every project; none for an unknown one. */
    Set<String> rolesOf(String user);

    /** Whether this user operates the factory. */
    default boolean isOperator(String user) {
        return false;
    }

    /** The login of this user on the platform that holds the repositories, or null if it is not known. */
    default String loginOf(String user) {
        return null;
    }
}
