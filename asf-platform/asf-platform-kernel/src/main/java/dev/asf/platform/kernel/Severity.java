package dev.asf.platform.kernel;

import java.util.Locale;
import java.util.Optional;

/** How much a finding about a change matters, from the least to the most. */
public enum Severity {
    LOW,
    MEDIUM,
    HIGH;

    public boolean atLeast(Severity other) {
        return ordinal() >= other.ordinal();
    }

    /** As files, reports and documents write it. */
    public String label() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Severity> of(String label) {
        for (var severity : values()) {
            if (severity.label().equals(label)) {
                return Optional.of(severity);
            }
        }
        return Optional.empty();
    }
}
