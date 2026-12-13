package dev.asf.llmgateway.api;

public class LlmException extends RuntimeException {

    private final boolean retryable;

    public LlmException(String message, boolean retryable, Throwable cause) {
        super(message, cause);
        this.retryable = retryable;
    }

    /** True if the same request may succeed later, for example after a rate limit or an outage. */
    public boolean isRetryable() {
        return retryable;
    }
}
