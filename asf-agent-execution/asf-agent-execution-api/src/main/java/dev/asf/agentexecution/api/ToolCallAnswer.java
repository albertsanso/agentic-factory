package dev.asf.agentexecution.api;

import java.util.UUID;

/**
 * What to do with a call. {@code toolCallId} is set for {@code ADMITTED}, {@code reason} for {@code DENIED},
 * and {@code result} with {@code error} for {@code REPLAY}.
 */
public record ToolCallAnswer(Decision decision, UUID toolCallId, String reason, String result, Boolean error) {

    public enum Decision {
        /** Run the tool, then report how it ended. */
        ADMITTED,
        /** Run nothing. */
        DENIED,
        /** Run nothing and answer with the result of the call that had this ID before. */
        REPLAY,
        /** Run nothing: a call with this ID was admitted, and what it did is not known. */
        UNKNOWN
    }

    public static ToolCallAnswer admitted(UUID toolCallId) {
        return new ToolCallAnswer(Decision.ADMITTED, toolCallId, null, null, null);
    }

    public static ToolCallAnswer denied(String reason) {
        return new ToolCallAnswer(Decision.DENIED, null, reason, null, null);
    }

    public static ToolCallAnswer replay(String result, boolean error) {
        return new ToolCallAnswer(Decision.REPLAY, null, null, result, error);
    }

    public static ToolCallAnswer unknown() {
        return new ToolCallAnswer(Decision.UNKNOWN, null, null, null, null);
    }
}
