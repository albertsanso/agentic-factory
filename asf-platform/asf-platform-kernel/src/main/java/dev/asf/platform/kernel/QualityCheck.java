package dev.asf.platform.kernel;

import java.util.Locale;
import java.util.Optional;

/** A check that the factory runs itself on a change, without the help of an agent. */
public enum QualityCheck {
    SECRETS,
    CODE,
    DEPENDENCIES,
    TESTS,
    TEST_ONLY,
    COVERAGE_GAIN,
    END_TO_END;

    /** As files and documents write it. */
    public String label() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public static Optional<QualityCheck> of(String label) {
        for (var check : values()) {
            if (check.label().equals(label)) {
                return Optional.of(check);
            }
        }
        return Optional.empty();
    }
}
