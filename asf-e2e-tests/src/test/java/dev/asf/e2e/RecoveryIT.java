package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * Kills processes at random while intents are delivered, then checks what must hold whatever was killed. Run
 * with the Maven profile {@code recovery}. The system properties {@code asf.recovery.intents} and
 * {@code asf.recovery.seed} set the number of intents and repeat a sequence of kills.
 */
class RecoveryIT {

    /** What may be killed. A worker is named by its number. */
    private record Victim(Service service, int number) {}

    private static final List<Victim> VICTIMS = List.of(
            new Victim(Service.CONTROL_PLANE, 0),
            new Victim(Service.WORKER, 0),
            new Victim(Service.WORKER, 1),
            new Victim(Service.TOOL_GATEWAY, 0),
            new Victim(Service.EXECUTION, 0));

    private static final String EXHAUSTED = "stopped responding on all 3 attempts";

    @TempDir
    Path repositories;

    @Test
    void noKillLosesOrRepeatsWork() throws Exception {
        var intents = Integer.getInteger("asf.recovery.intents", 100);
        var seed = Long.getLong("asf.recovery.seed", new Random().nextLong());
        log("%d intents, seed %d".formatted(intents, seed));
        var random = new Random(seed);
        var before = sandboxes(Factory.containerCli());

        try (var claude = new FakeClaude();
                var factory = new Factory(
                                claude.url(),
                                repositories,
                                DemoRepository::createIn,
                                "test-key",
                                // Long enough for a restarted control plane to hear from a worker again.
                                Map.of(Service.CONTROL_PLANE, Map.of("ASF_RUN_LEASE", "10s")))
                        .workers(2)) {
            try {
                // Slow enough for the kills to hit runs that are under way.
                claude.delayMillis = 1500;
                factory.start();
                var http = RestClient.create(factory.url(Service.CONTROL_PLANE));
                var items = new LinkedHashMap<String, String>();
                for (int i = 0; i < intents; i++) {
                    var marker = "intent-%03d".formatted(i);
                    items.put(submit(http, "Recovery intent " + marker), marker);
                }

                var kills = killWhileUnfinished(factory, http, items, random, deadline(intents));
                log("%d kills".formatted(kills));

                var ended = await().atMost(Duration.ofMinutes(3))
                        .pollInterval(Duration.ofSeconds(1))
                        .until(
                                () -> workItems(http, items),
                                all -> all.values().stream().allMatch(RecoveryIT::ended));
                assertThat(kills).as("too few kills to prove anything").isGreaterThanOrEqualTo(3);
                check(factory, http, items, ended, before, seed);
            } finally {
                for (var sandbox : newSandboxes(factory.cli(), before)) {
                    run(factory.cli(), "rm", "--force", sandbox);
                }
            }
        }
    }

    private static int killWhileUnfinished(
            Factory factory, RestClient http, Map<String, String> items, Random random, Duration limit)
            throws Exception {
        var deadline = System.nanoTime() + limit.toNanos();
        int kills = 0;
        while (System.nanoTime() < deadline) {
            // Far enough apart that most runs still finish: a kill can cost every run under way an attempt.
            Thread.sleep(random.nextInt(2000, 8000));
            if (workItems(http, items).values().stream().allMatch(RecoveryIT::ended)) {
                break;
            }
            var victim = VICTIMS.get(random.nextInt(VICTIMS.size()));
            var downtime = random.nextInt(100, 2000);
            log("kill %d: %s %d for %d ms".formatted(++kills, victim.service(), victim.number(), downtime));
            factory.kill(victim.service(), victim.number());
            Thread.sleep(downtime);
            factory.start(victim.service(), victim.number());
        }
        return kills;
    }

    /** The invariants of the design. All violations are reported together. */
    private static void check(
            Factory factory,
            RestClient http,
            Map<String, String> items,
            Map<String, JsonNode> ended,
            List<String> sandboxesBefore,
            long seed)
            throws Exception {
        var softly = new SoftAssertions();
        var done = 0;

        for (var entry : ended.entrySet()) {
            var marker = items.get(entry.getKey());
            var item = entry.getValue();
            if (item.path("status").asString().equals("BLOCKED")) {
                softly.assertThat(item.path("blockedReason").asString())
                        .as("1: %s is blocked for another reason than used-up attempts", marker)
                        .endsWith(EXHAUSTED);
                continue;
            }
            done++;
            var patch = http.get().uri("/work-items/{id}/changes", entry.getKey()).retrieve().body(String.class);
            var markers = FakeClaude.INTENT_MARKER
                    .matcher(patch == null ? "" : patch)
                    .results()
                    .map(result -> result.group())
                    .collect(Collectors.toSet());
            softly.assertThat(markers).as("4: the change of %s", marker).containsExactly(marker);
        }
        log("%d done, %d blocked".formatted(done, ended.size() - done));
        softly.assertThat(done).as("nothing was delivered").isPositive();

        softly.assertThat(query(factory, """
                        select work_item_id || ' ' || stage from agent_execution.run
                        where status = 'SUCCEEDED' group by work_item_id, stage having count(*) > 1"""))
                .as("2: stages with more than one successful run")
                .isEmpty();

        // The last events may still be on their way when the last work item ends.
        var undelivered = "select type || ' ' || event_id from platform.outbox where published_at is null";
        var unfinished = "select name || ' ' || workflow_uuid || ' ' || status from dbos.workflow_status"
                + " where status <> 'SUCCESS'";
        softly.assertThat(settled(factory, undelivered)).as("3: undelivered events").isEmpty();
        softly.assertThat(settled(factory, unfinished)).as("3: unfinished workflows").isEmpty();

        var exhausted = query(factory, "select id::text from agent_execution.run where result like '%" + EXHAUSTED + "'");
        // Until retry-failed-sandbox-removal, a sandbox also stays when its removal failed once.
        var notRemoved = notRemoved();
        Predicate<String> allowed =
                sandbox -> exhausted.stream().anyMatch(sandbox::contains) || notRemoved.contains(sandbox);
        var left = newSandboxes(factory.cli(), sandboxesBefore);
        for (var deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
                !left.stream().allMatch(allowed) && System.nanoTime() < deadline;
                left = newSandboxes(factory.cli(), sandboxesBefore)) {
            Thread.sleep(500);
        }
        var leaked = left.stream().filter(allowed.negate()).toList();
        for (var sandbox : leaked) {
            // The name is asf-<run>-<attempt>.
            var runId = sandbox.substring("asf-".length(), sandbox.lastIndexOf('-'));
            log("left behind: %s, of a run that is %s".formatted(sandbox, query(factory, """
                    select stage || ' ' || status || ' after attempt ' || attempt
                    from agent_execution.run where id = '%s'""".formatted(runId))));
        }
        softly.assertThat(leaked).as("5: sandboxes left behind").isEmpty();
        log("%d sandboxes left because their removal failed".formatted(left.stream().filter(notRemoved::contains).count()));

        log("repeat this sequence of kills with -Dasf.recovery.seed=" + seed);
        softly.assertAll();
    }

    /** The sandboxes that the control plane, over all its restarts, says it could not remove. */
    private static Set<String> notRemoved() throws IOException {
        var line = Pattern.compile("Sandbox (asf-\\S+) is left to expire");
        try (var lines = Files.lines(Path.of("target/asf-control-plane-runtime.log"))) {
            return lines.flatMap(text -> line.matcher(text).results())
                    .map(result -> result.group(1))
                    .collect(Collectors.toSet());
        }
    }

    private static Duration deadline(int intents) {
        return Duration.ofSeconds(60 + intents * 6L);
    }

    private static boolean ended(JsonNode item) {
        var status = item.path("status").asString();
        return status.equals("DONE") || status.equals("BLOCKED");
    }

    private static String submit(RestClient http, String text) {
        return http.post()
                .uri("/intents")
                .body(Map.of("requester", "recovery", "repository", "demo", "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private static Map<String, JsonNode> workItems(RestClient http, Map<String, String> items) {
        var all = new LinkedHashMap<String, JsonNode>();
        items.keySet().forEach(id -> all.put(id, http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class)));
        return all;
    }

    /** The rows once there are none, or those that are still there after a while. */
    private static List<String> settled(Factory factory, String sql) throws Exception {
        var deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        var rows = query(factory, sql);
        while (!rows.isEmpty() && System.nanoTime() < deadline) {
            Thread.sleep(500);
            rows = query(factory, sql);
        }
        return rows;
    }

    private static List<String> query(Factory factory, String sql) throws SQLException {
        try (var connection = factory.database();
                var statement = connection.createStatement();
                var result = statement.executeQuery(sql)) {
            var rows = new ArrayList<String>();
            while (result.next()) {
                rows.add(result.getString(1));
            }
            return rows;
        }
    }

    private static List<String> newSandboxes(String cli, List<String> before) throws Exception {
        var sandboxes = new ArrayList<>(sandboxes(cli));
        sandboxes.removeAll(before);
        return sandboxes;
    }

    private static List<String> sandboxes(String cli) throws Exception {
        return run(cli, "ps", "--filter", "name=asf-", "--format", "{{.Names}}").lines().toList();
    }

    private static String run(String... command) throws Exception {
        var process = new ProcessBuilder(command).start();
        var output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).isZero();
        return output;
    }

    private static void log(String message) {
        System.out.println("RecoveryIT: " + message);
    }
}
