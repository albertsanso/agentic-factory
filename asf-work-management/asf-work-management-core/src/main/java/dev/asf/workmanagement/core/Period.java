package dev.asf.workmanagement.core;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;

/** The {@code days} before {@code until}, which is not part of it. */
public record Period(int days, Instant until) {

    /** The lengths that people can choose. */
    public static final Set<Integer> LENGTHS = Set.of(7, 14, 30, 90);

    public Period {
        if (!LENGTHS.contains(days)) {
            throw new IllegalArgumentException("Not a length of a period: " + days);
        }
    }

    public Instant from() {
        return until.minus(Duration.ofDays(days));
    }

    /** The period of the same length that ends where this one starts. */
    public Period before() {
        return new Period(days, from());
    }

    public boolean contains(Instant time) {
        return !time.isBefore(from()) && time.isBefore(until);
    }
}
