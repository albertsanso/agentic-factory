package dev.asf.governance.core;

/** A refused request about automatic merging, with what to tell the person. */
public record MergeRefusal(MergeRejection rejection, String message) {

    public static MergeRefusal of(MergeRejection rejection) {
        return new MergeRefusal(rejection, rejection.message());
    }
}
