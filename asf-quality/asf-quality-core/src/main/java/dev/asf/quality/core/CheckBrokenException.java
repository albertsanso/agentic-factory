package dev.asf.quality.core;

/** A check could not run, or its result cannot be read; its message names the check. It is neither passed nor failed. */
public class CheckBrokenException extends RuntimeException {

    public CheckBrokenException(String message) {
        super(message);
    }
}
