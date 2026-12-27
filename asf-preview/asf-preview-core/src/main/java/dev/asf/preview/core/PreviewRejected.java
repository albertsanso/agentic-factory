package dev.asf.preview.core;

/** A preview cannot be started or found; the message says why, for the person who asked. */
public class PreviewRejected extends RuntimeException {

    public enum Reason {
        NOT_FOUND,
        /** Not in this state of the work item, or not for this repository. */
        REFUSED,
        /** As many previews exist as are allowed. */
        LIMIT
    }

    private final Reason reason;

    public PreviewRejected(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
