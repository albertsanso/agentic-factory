package dev.asf.llmgateway.runtime;

/**
 * The size of a conversation, in input tokens, at which it is summarised; 0 turns that off. Claude takes no smaller
 * value than 50,000.
 */
record CompactionThreshold(int tokens) {

    private static final int MINIMUM = 50_000;

    CompactionThreshold {
        if (tokens != 0 && tokens < MINIMUM) {
            throw new IllegalArgumentException(
                    "asf.llm.compact-at-tokens (ASF_LLM_COMPACT_AT_TOKENS) must be 0, which turns it off, or at least "
                            + MINIMUM + ", but is " + tokens);
        }
    }
}
