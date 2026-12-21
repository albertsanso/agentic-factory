package dev.asf.quality.core;

/** Why a finding was not accepted. */
public enum AcceptRejection {
    NOT_FOUND("There is no such work item"),
    NOT_AN_APPROVER("Only a user with the approver role 'security' can accept a finding"),
    REQUESTER("Who requested the work cannot accept its findings"),
    NO_REASON("A reason is required"),
    UNKNOWN_FINDING("No verification of this work item has a finding with this fingerprint");

    private final String message;

    AcceptRejection(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
