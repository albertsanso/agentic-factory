package dev.asf.llmgateway.core;

import dev.asf.llmgateway.core.domain.model.TokenUsage;
import java.util.List;

public class ModelFailure extends RuntimeException {

    private final boolean retryable;
    private final transient List<TokenUsage> usages;

    public ModelFailure(String message, boolean retryable, Throwable cause) {
        this(message, retryable, cause, List.of());
    }

    public ModelFailure(String message, boolean retryable, Throwable cause, List<TokenUsage> usages) {
        super(message, cause);
        this.retryable = retryable;
        this.usages = List.copyOf(usages);
    }

    /** What the call used until it failed; empty if no answer had started. */
    public List<TokenUsage> usages() {
        return usages;
    }

    /** True if the same request may succeed later, for example after a rate limit or an outage. */
    public boolean isRetryable() {
        return retryable;
    }
}
