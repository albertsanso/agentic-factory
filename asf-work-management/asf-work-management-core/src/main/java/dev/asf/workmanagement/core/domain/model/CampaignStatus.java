package dev.asf.workmanagement.core.domain.model;

/** {@code PREPARING} is before the start; {@code DONE} and {@code ENDED} are final. */
public enum CampaignStatus {
    PREPARING,
    RUNNING,
    STOPPED,
    /** Every chosen repository ended. */
    DONE,
    /** A person ended it earlier. */
    ENDED
}
