package dev.asf.governance.core;

/** Why a request about automatic merging was refused. */
public enum MergeRejection {
    NOT_ALLOWED("Only an operator or a person with the approver role 'security' can stop automatic merging"),
    MAY_NOT_LIFT("Only an operator who also has the approver role 'security' can lift the stop"),
    NO_REASON("Lifting the stop needs a reason"),
    OUTDATED("Somebody used the switch just now: look at it again"),
    UNKNOWN("This work item has no merge to review"),
    NOT_DRAWN("This merge was not drawn for review"),
    ALREADY_DECIDED("This merge was reviewed already"),
    REQUESTER("You requested this work, so somebody else reviews it"),
    NOT_A_REVIEWER("Only a person with the approver role 'code-owner' in the project reviews a merge"),
    ANOTHER_COMMIT("The decision names another commit than the one that was merged"),
    NO_DESCRIPTION("A defect needs a description"),
    DESCRIPTION_TOO_LONG("The description of a defect has at most 4000 characters");

    private final String message;

    MergeRejection(String message) {
        this.message = message;
    }

    public String message() {
        return message;
    }
}
