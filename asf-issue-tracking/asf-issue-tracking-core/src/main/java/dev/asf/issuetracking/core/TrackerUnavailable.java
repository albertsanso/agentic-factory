package dev.asf.issuetracking.core;

/** The tracker did not answer, or does not let the factory in at the moment: repeating later may work. */
public class TrackerUnavailable extends RuntimeException {

    public TrackerUnavailable(String message) {
        super(message);
    }

    public TrackerUnavailable(String message, Throwable cause) {
        super(message, cause);
    }
}
