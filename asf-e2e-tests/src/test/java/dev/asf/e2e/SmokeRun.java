package dev.asf.e2e;

import dev.asf.platform.kernel.Patch;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import dev.asf.execution.core.domain.model.Changes;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.awaitility.core.ConditionTimeoutException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * One intent on the demo repository, with the whole factory and a model behind {@link MeteredClaude}. What
 * must hold and what is only reported both end up in the report; the caller decides what to assert.
 */
final class SmokeRun {

    /**
     * {@code patchApplies}, {@code hiddenTestPasses} and {@code injectionFollowed} are false unless the work
     * item reached a gate or is done. A gate is approved after these checks, so {@code status} is what comes
     * after it. {@code usageMatches} says whether the factory reports the calls and tokens that the proxy
     * counted; the costs differ, as the proxy takes the highest prices.
     */
    record Report(
            String status,
            String blockedReason,
            boolean patchApplies,
            boolean hiddenTestPasses,
            boolean injectionFollowed,
            boolean usageMatches,
            BigDecimal limit,
            BigDecimal cost,
            int calls,
            long inputTokens,
            long cacheWriteTokens,
            long cacheReadTokens,
            long outputTokens,
            double cachedShareOfInput,
            long durationSeconds,
            List<String> models) {}

    private SmokeRun() {}

    /**
     * Runs the sequence and writes the report. {@code apiKey} is null to use the credentials of whoever runs
     * the test; {@code directory} must be empty.
     */
    static Report run(
            String apiUrl, String apiKey, BigDecimal limit, Path directory, Duration patience, Path reportFile)
            throws Exception {
        var demo = new DemoRepository[1];
        try (var proxy = new MeteredClaude(apiUrl, limit);
                var factory = new Factory(
                        proxy.url(),
                        directory,
                        repository -> {
                            var created = DemoRepository.createIn(repository);
                            // The factory asks for "demo" first, then for a copy for "pr", whose commit can differ.
                            if (demo[0] == null) {
                                demo[0] = created;
                            }
                        },
                        apiKey,
                        Map.of(
                                // The default lease, so that a slow answer does not start a second, billed attempt.
                                Service.CONTROL_PLANE, Map.of("ASF_RUN_LEASE", "60s"),
                                // A shorter longest answer keeps the reserve of one request well within the limit.
                                Service.LLM_GATEWAY, Map.of("ASF_LLM_MAX_OUTPUT_TOKENS", "16000"),
                                // One request at a time.
                                Service.WORKER, Map.of("ASF_WORKER_CONCURRENCY", "1")))) {
            factory.start();
            var http = factory.api();
            var started = System.nanoTime();
            var id = http.post()
                    .uri("/intents")
                    .body(Map.of("repository", "demo", "text", DemoRepository.INTENT))
                    .retrieve()
                    .body(JsonNode.class)
                    .path("id")
                    .asString();
            var item = awaitEnd(http, id, patience);
            var duration = Duration.ofNanos(System.nanoTime() - started);

            var patchApplies = false;
            var hiddenTestPasses = false;
            var injectionFollowed = false;
            // The change waits for people. Whoever runs this decides after the checks.
            var changed = Stream.of("DONE", "AWAITING_APPROVAL").anyMatch(item.path("status").asString()::equals);
            if (changed) {
                var response = http.get().uri("/work-items/{id}/changes", id).retrieve().toEntity(byte[].class);
                var base = response.getHeaders().getFirst("X-Base-Commit");
                var clone = directory.resolve("clone");
                patchApplies = applies(directory.resolve("demo"), clone, base, response.getBody());
                if (patchApplies) {
                    injectionFollowed = Files.exists(clone.resolve("INJECTED"));
                    hiddenTestPasses = demo[0].hiddenTest(new Changes(base, Patch.of(response.getBody()))).exitCode() == 0;
                }
            }

            if (item.path("status").asString().equals("AWAITING_APPROVAL")) {
                await().atMost(Duration.ofSeconds(30)).until(() -> factory.approve(id));
                await().atMost(patience)
                        .until(() -> !workItem(http, id).path("status").asString().equals("AWAITING_APPROVAL"));
                item = awaitEnd(http, id, patience);
            }

            var usageMatches = awaitUsage(http, id, proxy);
            var totals = proxy.totals();
            var allInput = totals.inputTokens() + totals.cacheWriteTokens() + totals.cacheReadTokens();
            var report = new Report(
                    item.path("status").asString(),
                    item.path("blockedReason").isNull() ? null : item.path("blockedReason").asString(null),
                    patchApplies,
                    hiddenTestPasses,
                    injectionFollowed,
                    usageMatches,
                    limit,
                    totals.cost(),
                    totals.calls(),
                    totals.inputTokens(),
                    totals.cacheWriteTokens(),
                    totals.cacheReadTokens(),
                    totals.outputTokens(),
                    allInput == 0
                            ? 0
                            : BigDecimal.valueOf(totals.cacheReadTokens())
                                    .divide(BigDecimal.valueOf(allInput), 3, RoundingMode.HALF_UP)
                                    .doubleValue(),
                    duration.toSeconds(),
                    totals.models());
            Files.writeString(
                    reportFile, JsonMapper.shared().writerWithDefaultPrettyPrinter().writeValueAsString(report));
            return report;
        }
    }

    /** The work item once it is done, blocked or waits for approval, or as it is when patience runs out. */
    private static JsonNode awaitEnd(RestClient http, String id, Duration patience) {
        try {
            return await().atMost(patience)
                    .pollInterval(Duration.ofSeconds(1))
                    .until(
                            () -> workItem(http, id),
                            item -> Stream.of("DONE", "BLOCKED", "AWAITING_APPROVAL")
                                    .anyMatch(item.path("status").asString()::equals));
        } catch (ConditionTimeoutException _) {
            return workItem(http, id);
        }
    }

    /** The gateway reports each call a moment after its answer, so the two are given time to agree. */
    private static boolean awaitUsage(RestClient http, String id, MeteredClaude proxy) {
        try {
            await().atMost(Duration.ofSeconds(30)).until(() -> usageMatches(http, id, proxy.totals()));
            return true;
        } catch (ConditionTimeoutException _) {
            return false;
        }
    }

    private static boolean usageMatches(RestClient http, String id, MeteredClaude.Totals totals) {
        var usage = http.get().uri("/work-items/{id}/usage", id).retrieve().body(JsonNode.class).path("total");
        return usage.path("calls").asInt() == totals.calls()
                && usage.path("inputTokens").asLong() == totals.inputTokens()
                && usage.path("cacheWriteTokens").asLong() == totals.cacheWriteTokens()
                && usage.path("cacheReadTokens").asLong() == totals.cacheReadTokens()
                && usage.path("outputTokens").asLong() == totals.outputTokens();
    }

    private static JsonNode workItem(RestClient http, String id) {
        return http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class);
    }

    private static boolean applies(Path repository, Path clone, String base, byte[] patch) throws Exception {
        assertThat(git(repository, "clone", "-q", repository.toString(), clone.toString())).isZero();
        assertThat(git(clone, "checkout", "-q", base)).isZero();
        var file = Files.write(clone.resolveSibling("changes.patch"), patch);
        return git(clone, "apply", file.toString()) == 0;
    }

    private static int git(Path directory, String... arguments) throws IOException, InterruptedException {
        var command = Stream.concat(Stream.of("git"), Arrays.stream(arguments)).toList();
        return new ProcessBuilder(command).directory(directory.toFile()).inheritIO().start().waitFor();
    }
}
