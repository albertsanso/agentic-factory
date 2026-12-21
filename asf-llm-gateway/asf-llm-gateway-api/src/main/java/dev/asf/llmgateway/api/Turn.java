package dev.asf.llmgateway.api;

import java.util.List;

/**
 * One entry of a conversation; exactly one field is set. {@code assistant} is the {@link Completion#turn()}
 * of an earlier answer. Conversations only ever grow: a provider can reject one whose earlier turns changed. That holds
 * after a summary ({@link Completion.Outcome#COMPACTED}) too: the provider ignores what precedes the latest one.
 */
public record Turn(String user, String assistant, List<ToolOutput> toolOutputs) {

    public static Turn user(String text) {
        return new Turn(text, null, null);
    }

    public static Turn assistant(String turn) {
        return new Turn(null, turn, null);
    }

    /** Must answer every call of the preceding assistant turn. */
    public static Turn toolOutputs(List<ToolOutput> outputs) {
        return new Turn(null, null, outputs);
    }
}
