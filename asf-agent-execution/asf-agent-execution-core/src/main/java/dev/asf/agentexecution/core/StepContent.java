package dev.asf.agentexecution.core;

import java.util.List;
import java.util.UUID;

/**
 * The content of one step of a run. {@code missing} says why there is none, {@code resultMissing} why only the result of
 * a tool call is missing. Every text is cut after {@link Text#LIMIT} characters, and says how long it was.
 *
 * <p>Of a model call: {@code system} (only in the first call of an attempt), the new {@code turns}, {@code reasoning},
 * {@code text} and {@code toolCalls}. Of a tool call: {@code arguments} and {@code result}. Of an artifact:
 * {@code artifact}, its report or patch.
 */
public record StepContent(
        UUID runId,
        String kind,
        String stepId,
        Missing missing,
        Missing resultMissing,
        Text system,
        List<Turn> turns,
        Text reasoning,
        Text text,
        List<Call> toolCalls,
        Text arguments,
        Result result,
        Text artifact) {

    public enum Reason {
        /** The content was deleted after its retention. */
        EXPIRED,
        /** The gateway left it out; {@code detail} says why. */
        OMITTED,
        /** An old worker, a lost report, or a call without an ID. */
        NOT_RECORDED,
        /** No answered model call holds it yet. */
        NOT_SENT
    }

    public record Missing(Reason reason, String detail) {

        public static Missing of(Reason reason) {
            return new Missing(reason, null);
        }
    }

    /** {@code length} is that of the whole text, which {@code cut} says was longer than what is here. */
    public record Text(String text, int length, boolean cut) {

        public static final int LIMIT = 100_000;

        public static Text of(String text) {
            if (text == null) {
                return null;
            }
            if (text.length() <= LIMIT) {
                return new Text(text, text.length(), false);
            }
            // Never half of a character that takes two places.
            var end = Character.isHighSurrogate(text.charAt(LIMIT - 1)) ? LIMIT - 1 : LIMIT;
            return new Text(text.substring(0, end), text.length(), true);
        }
    }

    /** A turn that was sent to the model: what a person or the factory said, or the output of a tool. */
    public record Turn(String kind, String callId, boolean error, Text text) {}

    public record Call(String id, String name, Text arguments) {}

    public record Result(Text text, boolean error) {}
}
