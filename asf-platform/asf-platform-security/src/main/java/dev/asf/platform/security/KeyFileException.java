package dev.asf.platform.security;

/** A key file is missing, unreadable or not a key. The message names the file. */
public class KeyFileException extends RuntimeException {

    public KeyFileException(String message) {
        super(message);
    }

    public KeyFileException(String message, Throwable cause) {
        super(message, cause);
    }
}
