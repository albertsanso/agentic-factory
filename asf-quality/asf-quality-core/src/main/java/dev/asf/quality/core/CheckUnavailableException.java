package dev.asf.quality.core;

/** A check could not run for now; its message names the check. */
public class CheckUnavailableException extends RuntimeException {

    public CheckUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
