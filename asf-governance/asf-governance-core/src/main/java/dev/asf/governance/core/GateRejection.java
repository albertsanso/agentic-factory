package dev.asf.governance.core;

/** Why a decision about a gate was refused. */
public enum GateRejection {
    NOT_FOUND("There is no such gate"),
    REQUESTER("You requested this work, so somebody else must decide about it"),
    NOT_AN_APPROVER("You do not have this approver role"),
    CLOSED("The gate is already decided or withdrawn"),
    OTHER_CHANGE("The gate is about another change than the one you name"),
    ROLE_NOT_MISSING("The gate does not wait for an approval of this role"),
    ALREADY_APPROVED("You have already approved this gate"),
    NO_COMMENT("A request for changes needs a comment");

    private final String message;

    GateRejection(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
