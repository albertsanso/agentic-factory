package dev.asf.workmanagement.core;

/** Why something about a campaign was not done. */
public record CampaignRefusal(Reason reason, String message) {

    public enum Reason {
        INVALID,
        UNKNOWN,
        /** The state does not allow it, or it was changed since the caller saw it. */
        CONFLICT,
        /** Something that must be asked cannot be asked at the moment. */
        UNAVAILABLE
    }
}
