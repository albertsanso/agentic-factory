package dev.asf.agentworker.core.domain.model;

import java.time.Duration;

/**
 * {@code modelCalls} bounds the cost of a run, and {@code retries} the repeats of one model call. {@code retryDelay}
 * doubles after each failed model call. It is also the first delay before the tools are opened or the context pack is
 * asked for again, which doubles up to 30 seconds. {@code packWait} is how long a run waits for its context pack, and
 * so for its sandbox, before it is left for another attempt.
 */
public record AgentLimits(int modelCalls, int retries, Duration retryDelay, Duration packWait) {

    /** Longer than a restart of the processes behind the tools, or a short repair. */
    private static final Duration PACK_WAIT = Duration.ofMinutes(5);

    public AgentLimits(int modelCalls, int retries, Duration retryDelay) {
        this(modelCalls, retries, retryDelay, PACK_WAIT);
    }
}
