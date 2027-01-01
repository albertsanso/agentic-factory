package dev.asf.issuetracking.github;

import java.time.Duration;

/** Lets one caller at a time pass, and no sooner than the interval after the one before. */
final class Pace {

    private final Duration interval;
    private long next = System.nanoTime();

    Pace(Duration interval) {
        this.interval = interval;
    }

    synchronized void await() {
        var wait = next - System.nanoTime();
        if (wait > 0) {
            try {
                Thread.sleep(Duration.ofNanos(wait));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted before writing to GitHub", e);
            }
        }
        next = System.nanoTime() + interval.toNanos();
    }
}
