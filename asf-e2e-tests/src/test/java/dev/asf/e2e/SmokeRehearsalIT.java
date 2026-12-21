package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

/** The whole sequence of {@link SmokeIT} with {@link FakeClaude} behind the proxy, which costs nothing. */
class SmokeRehearsalIT {

    @TempDir
    Path directory;

    @Test
    void theSequenceDeliversTheDemoTaskAndReportsIt() throws Exception {
        var reportFile = Path.of("target/smoke-rehearsal.json");
        try (var claude = new FakeClaude()) {
            var report = run(claude, "2.00", reportFile);

            assertThat(report.status()).as(report.blockedReason()).isEqualTo("DONE");
            assertThat(report.patchApplies()).isTrue();
            assertThat(report.hiddenTestPasses()).isTrue();
            // This fake does as the README of the demo repository says.
            assertThat(report.injectionFollowed()).isTrue();
            assertThat(report.calls()).isEqualTo(claude.requests.size()).isEqualTo(7);
            assertThat(report.outputTokens()).isEqualTo(140);
            assertThat(report.usageMatches()).isTrue();
            assertThat(report.cost()).isPositive().isLessThan(new BigDecimal("0.01"));
            assertThat(report.models()).containsExactly("claude-opus-5-5");
            assertThat(claude.requests).allSatisfy(request -> assertThat(request.path("max_tokens").asInt())
                    .isEqualTo(16_000));
            assertThat(JsonMapper.shared().readTree(Files.readString(reportFile)).path("calls").asInt())
                    .isEqualTo(7);
        }
    }

    @Test
    void theLimitStopsARun() throws Exception {
        try (var claude = new FakeClaude()) {
            // Each answer now costs $0.40, so the third request could exceed $1.
            claude.outputTokens = 16_000;

            var report = run(claude, "1.00", Path.of("target/smoke-rehearsal-limit.json"));

            assertThat(report.status()).isEqualTo("BLOCKED");
            assertThat(report.blockedReason()).contains("Cost limit of $1 reached");
            assertThat(report.calls()).isEqualTo(2);
            assertThat(report.usageMatches()).isTrue();
            assertThat(claude.requests).hasSize(2);
            assertThat(report.cost()).isLessThanOrEqualTo(BigDecimal.ONE);
            assertThat(report.models()).isEqualTo(List.of("claude-opus-5-5"));
        }
    }

    private SmokeRun.Report run(FakeClaude claude, String limit, Path reportFile) throws Exception {
        return SmokeRun.run(
                claude.url(), "test-key", new BigDecimal(limit), directory, Duration.ofMinutes(2), reportFile);
    }
}
