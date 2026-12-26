package dev.asf.toolgateway.core;

/** A server could not be listed. The message names it and holds no credential. */
public class ExternalServerException extends Exception {

    public ExternalServerException(String message) {
        super(message);
    }
}
