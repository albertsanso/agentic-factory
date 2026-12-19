package dev.asf.platform.messaging;

import java.time.Duration;

/** How often an event is attempted, and how long to wait in between: twice as long after each failure. */
public record RetryPolicy(int maxAttempts, Duration firstDelay, Duration maxDelay) {

    public RetryPolicy {
        if (maxAttempts <= 0) {
            throw new IllegalArgumentException("The attempts of an event must be above zero: " + maxAttempts);
        }
        if (!firstDelay.isPositive() || !maxDelay.isPositive()) {
            throw new IllegalArgumentException(
                    "The retry delays must be above zero: " + firstDelay + " and " + maxDelay);
        }
    }

    /** The wait before the next attempt, after this many failed ones. */
    public Duration delayAfter(int failures) {
        var delay = firstDelay;
        for (var i = 1; i < failures; i++) {
            // Compared this way, doubling cannot overflow.
            if (delay.compareTo(maxDelay.minus(delay)) >= 0) {
                return maxDelay;
            }
            delay = delay.multipliedBy(2);
        }
        return delay.compareTo(maxDelay) < 0 ? delay : maxDelay;
    }
}
