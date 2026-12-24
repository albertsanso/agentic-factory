package dev.asf.governance.core;

/** Why the activation of a policy version was refused. */
public enum PolicyRejection {
    /** The person does not have the approver role that changes the policy. */
    NOT_A_SECURITY_APPROVER,
    NO_REASON,
    UNKNOWN_VERSION,
    /** The person compared with a version that is not the active one, or no longer. */
    NOT_THE_ACTIVE_VERSION,
    ALREADY_ACTIVE,
    /** The version lacks a mandatory rule, which a later release than that of its publication may have added. */
    MANDATORY_RULE_BROKEN,
    /** A project has a risk class that the version does not define. */
    CLASS_IN_USE_MISSING
}
