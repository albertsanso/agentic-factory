package dev.asf.changedelivery.core.domain.model;

/**
 * Something that holds the sign-off of a release. {@code key} names it for a statement, which closes only points of the
 * kinds that {@link Kind#statable()} says.
 */
public record OpenPoint(String key, Kind kind, String description) {

    public enum Kind {
        READING,
        UNREADABLE,
        NOTHING_NEW,
        UNRECORDED_MERGE,
        BUILD,
        UNTESTED_CRITERION,
        OUTSIDE_CHANGE,
        NO_REASON;

        public boolean statable() {
            return this == UNTESTED_CRITERION || this == OUTSIDE_CHANGE || this == NO_REASON;
        }
    }
}
