package dev.asf.platform.security;

/** A token is not accepted. The message says why and never contains the token. */
public class InvalidTokenException extends RuntimeException {

    public InvalidTokenException(String message) {
        super(message);
    }
}
