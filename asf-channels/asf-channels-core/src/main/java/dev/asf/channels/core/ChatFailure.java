package dev.asf.channels.core;

import java.time.Duration;

/**
 * The chat system did not take something. A {@code permanent} failure is not changed by trying again. {@code retryAfter}
 * is what the chat system asks to wait, or null. The message holds no credential.
 */
public class ChatFailure extends RuntimeException {

    private final boolean permanent;
    private final Duration retryAfter;

    private ChatFailure(String message, boolean permanent, Duration retryAfter) {
        super(message);
        this.permanent = permanent;
        this.retryAfter = retryAfter;
    }

    public static ChatFailure permanent(String message) {
        return new ChatFailure(message, true, null);
    }

    public static ChatFailure temporary(String message) {
        return new ChatFailure(message, false, null);
    }

    public static ChatFailure temporary(String message, Duration retryAfter) {
        return new ChatFailure(message, false, retryAfter);
    }

    public boolean permanent() {
        return permanent;
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
