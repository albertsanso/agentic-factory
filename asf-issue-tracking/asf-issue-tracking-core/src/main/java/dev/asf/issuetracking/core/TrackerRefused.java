package dev.asf.issuetracking.core;

/** The tracker refuses and repeating will not change that: the issue is deleted, locked or moved. */
public class TrackerRefused extends RuntimeException {

    public TrackerRefused(String message) {
        super(message);
    }
}
