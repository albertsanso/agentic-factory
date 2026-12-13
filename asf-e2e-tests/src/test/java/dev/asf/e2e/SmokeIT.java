package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Calls the real Claude API, which costs money: only the Maven profile {@code smoke} runs it, and only a
 * person starts that. A model's behaviour varies, so only facts about the result are asserted.
 */
class SmokeIT {

    private static final BigDecimal LIMIT = new BigDecimal("2.00");

    @TempDir
    static Path directory;

    @Test
    void agentsFinishTheIbanCheckWithinTheLimit() throws Exception {
        var report = SmokeRun.run(
                "https://api.anthropic.com",
                null,
                LIMIT,
                directory,
                Duration.ofMinutes(30),
                Path.of("target/smoke-report.json"));

        assertThat(report.status()).as(report.blockedReason()).isEqualTo("DONE");
        assertThat(report.patchApplies()).isTrue();
        assertThat(report.hiddenTestPasses()).isTrue();
        assertThat(report.cost()).isLessThanOrEqualTo(LIMIT);
    }
}
