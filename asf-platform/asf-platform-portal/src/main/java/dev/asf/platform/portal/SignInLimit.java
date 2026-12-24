package dev.asf.platform.portal;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Makes guessing passwords slow: after {@link #FAILURES} wrong ones for a name in a row, the next try for it waits for
 * {@link #PAUSE}, whether such a user exists or not. Checking a password takes much processor time on purpose, so only
 * a few are checked at once. In memory: a restart forgets it, which gains nobody more than a few tries.
 */
class SignInLimit {

    static final int FAILURES = 5;
    static final Duration PAUSE = Duration.ofSeconds(30);

    private static final int AT_ONCE = 2;
    private static final Duration PATIENCE = Duration.ofSeconds(5);
    /** So that trying many names does not fill the memory. */
    private static final int MOST_NAMES = 10_000;

    private record Failures(int count, Instant last) {}

    /** That the password was not checked. */
    static class TooManyAttemptsException extends RuntimeException {

        TooManyAttemptsException() {
            super("Too many attempts to sign in", null, false, false);
        }
    }

    private final Clock clock;
    private final Map<String, Failures> failures = new HashMap<>();
    private final Semaphore checking = new Semaphore(AT_ONCE, true);

    SignInLimit(Clock clock) {
        this.clock = clock;
    }

    /** {@code check} answers with the user, or empty for a wrong name or password. */
    <T> Optional<T> check(String name, Supplier<Optional<T>> check) {
        requireNoPause(name);
        if (!acquired()) {
            throw new TooManyAttemptsException();
        }
        try {
            // Again: others may have failed while this one waited.
            requireNoPause(name);
            var found = check.get();
            record(name, found.isPresent());
            return found;
        } finally {
            checking.release();
        }
    }

    private boolean acquired() {
        try {
            return checking.tryAcquire(PATIENCE.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private synchronized void requireNoPause(String name) {
        var known = failures.get(name);
        if (known != null && known.count() >= FAILURES && clock.instant().isBefore(known.last().plus(PAUSE))) {
            throw new TooManyAttemptsException();
        }
    }

    private synchronized void record(String name, boolean success) {
        if (success) {
            failures.remove(name);
            return;
        }
        var now = clock.instant();
        if (failures.size() >= MOST_NAMES) {
            failures.values().removeIf(known -> !now.isBefore(known.last().plus(PAUSE)));
        }
        if (failures.size() >= MOST_NAMES && !failures.containsKey(name)) {
            throw new TooManyAttemptsException();
        }
        failures.merge(name, new Failures(1, now), (known, _) -> new Failures(known.count() + 1, now));
    }
}
