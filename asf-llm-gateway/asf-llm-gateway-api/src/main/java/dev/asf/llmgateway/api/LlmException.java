package dev.asf.llmgateway.api;

public class LlmException extends RuntimeException {

    private final boolean retryable;

    private final boolean budgetUsedUp;

    public LlmException(String message, boolean retryable, Throwable cause) {
        this(message, retryable, false, cause);
    }

    private LlmException(String message, boolean retryable, boolean budgetUsedUp, Throwable cause) {
        super(message, cause);
        this.retryable = retryable;
        this.budgetUsedUp = budgetUsedUp;
    }

    /** The budget of the run or of its work item is used up: no retry helps until a person raises it. */
    public static LlmException budgetUsedUp(String message, Throwable cause) {
        return new LlmException(message, false, true, cause);
    }

    public boolean isBudgetUsedUp() {
        return budgetUsedUp;
    }

    /** True if the same request may succeed later, for example after a rate limit or an outage. */
    public boolean isRetryable() {
        return retryable;
    }
}
