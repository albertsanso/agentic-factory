package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What stops the start, as the beans refuse it. */
class CanarySettingsTest {

    @ParameterizedTest
    @CsvSource({
        "0, 40, 30, asf.canary.min-work-items must be at least 1",
        "10, -1, 30, asf.canary.max-blocked must be a percentage",
        "10, 101, 30, asf.canary.max-blocked must be a percentage",
        "10, 40, -1, asf.canary.max-failed-runs must be a percentage",
        "10, 40, 101, asf.canary.max-failed-runs must be a percentage"
    })
    void refusesLimitsOutOfRange(int minWorkItems, int maxBlocked, int maxFailedRuns, String message) {
        assertThatThrownBy(() -> CanarySweep.canaryRules(minWorkItems, maxBlocked, maxFailedRuns))
                .hasMessageContaining(message);
    }

    @Test
    void takesTheEndsOfTheRange() {
        assertThat(CanarySweep.canaryRules(1, 0, 100).maxFailedRuns()).isEqualTo(100);
    }

    @Test
    void refusesAnIntervalThatIsNotAboveZero() {
        assertThatThrownBy(() -> new CanarySweep().judgeCanaries(null, Duration.ZERO))
                .hasMessageContaining("asf.canary.sweep-interval must be above zero");
    }
}
