package dev.asf.quality.core;

/** A suite that cannot be published; the message names the file and the problem. */
public class InvalidSuiteException extends RuntimeException {

    public InvalidSuiteException(String message) {
        super(message);
    }
}
