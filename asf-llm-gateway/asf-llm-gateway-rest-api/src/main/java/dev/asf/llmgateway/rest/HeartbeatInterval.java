package dev.asf.llmgateway.rest;

import java.time.Duration;

/** The longest silence towards a worker that waits for an answer in an event stream. */
public record HeartbeatInterval(Duration duration) {

    private static final Duration LONGEST = Duration.ofSeconds(15);

    public HeartbeatInterval {
        if (duration.isNegative() || duration.isZero() || duration.compareTo(LONGEST) > 0) {
            throw new IllegalArgumentException(
                    "asf.llm.heartbeat-interval (ASF_LLM_HEARTBEAT_INTERVAL) must be longer than 0 and at most "
                            + LONGEST.toSeconds() + " seconds, but is " + duration);
        }
    }
}
