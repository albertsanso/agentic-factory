package dev.asf.governance.core;

/** Why a decision about a gate was refused. */
public enum GateRejection {
    NOT_FOUND("There is no such gate"),
    REQUESTER("You requested this work, so somebody else must decide about it"),
    ONLY_REQUESTER("Only the person who requested this work can decide about its specification"),
    OWN_COMMIT("You wrote or committed a commit of this change, so somebody else must decide about it"),
    UNKNOWN_LOGIN("The change holds commits that people pushed, and your GitHub login is not known, so it cannot "
            + "be checked that you did not write them"),
    NOT_AN_APPROVER("You do not have this approver role"),
    CLOSED("The gate is already decided or withdrawn"),
    OTHER_CHANGE("The gate is about another change than the one you name"),
    ROLE_NOT_MISSING("The gate does not wait for an approval of this role"),
    ALREADY_APPROVED("You have already approved this gate"),
    NO_COMMENT("A request for changes needs a comment"),
    SIGNATURE_REQUIRED("This gate needs a signed approval: approve it in the portal, with your password");

    private final String message;

    GateRejection(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
