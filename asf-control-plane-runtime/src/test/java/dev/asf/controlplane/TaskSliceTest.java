package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpServer;
import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunQueue;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.agentexecution.client.HttpRunAccess;
import dev.asf.agentexecution.client.HttpRunQueue;
import dev.asf.governance.rest.GateController.DecisionRequest;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.security.ServiceName;
import dev.asf.workmanagement.rest.WorkItemController.IntentRequest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The tasks of a plan with a real database and the real workflows; the test plays the agents and the sandboxes. */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "asf.outbox.poll-interval=50ms",
            "asf.task-merges.sweep-interval=50ms",
            "asf.agents-dir=../config/agents",
            "asf.policies-dir=../config/policies",
            "asf.quality-file=../config/quality.yaml"
        })
class TaskSliceTest {

    private static final String WORKFLOW = """
            workflow: simple
            version: 3.0.0
            feedback-to: implement
            stages:
              - id: plan
                agent: planner
              - id: implement
                agent: coder
                tasks: { max-parallel: 2 }
                gate:
                  return-to: implement
                  approvers: { code-owner: 0 }
              - id: test
                agent: tester
                rework: { stage: implement, max-rounds: 3 }
            """;

    private static final JsonMapper JSON = JsonMapper.shared();

    @TestConfiguration
    static class Database {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17-alpine");
        }
    }

    @TempDir
    static Path directory;

    private static Identities identities;
    private static String requester;
    private static String owner;
    private static String auditor;

    private static synchronized Identities identities() {
        if (identities == null) {
            identities = Identities.in(directory);
            requester = identities.addUser("ann", "requester");
            owner = identities.addUser("owner", "requester", "code-owner", "security");
            auditor = identities.addUser("auditor", "auditor");
        }
        return identities;
    }

    /** What the sandbox of a run or a merge holds in the end, by the ID of either; a merge holds "merged". */
    private static final Map<String, String> CHANGES = new ConcurrentHashMap<>();
    /** The files that the next merges find in conflict, a clean one for each empty text. */
    private static final Queue<String> CONFLICTS = new ConcurrentLinkedQueue<>();
    /** What a merge waits for, so that a test can look at it. */
    private static volatile CountDownLatch mergeMayGoOn = new CountDownLatch(0);

    private static final HttpServer EXECUTION = execution();

    private static HttpServer execution() {
        try {
            var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.setExecutor(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/", exchange -> {
                try (exchange) {
                    var path = exchange.getRequestURI().getPath();
                    exchange.getRequestBody().readAllBytes();
                    if (path.endsWith("/merge")) {
                        mergeMayGoOn.await();
                    }
                    if (path.endsWith("/merge") || exchange.getRequestMethod().equals("DELETE")) {
                        exchange.sendResponseHeaders(204, -1);
                        return;
                    }
                    var body = "[]";
                    if (path.equals("/repositories")) {
                        body = "[\"demo\"]";
                    } else if (path.endsWith("/conflicts")) {
                        var file = CONFLICTS.poll();
                        body = file == null || file.isEmpty() ? "[]" : "[\"" + file + "\"]";
                    } else if (path.endsWith("/changes")) {
                        exchange.getResponseHeaders().set("X-Base-Commit", "abc");
                        body = patch(CHANGES.getOrDefault(path.split("/")[2], "merged"));
                    }
                    var bytes = body.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set(
                            "Content-Type",
                            path.endsWith("/changes") ? "application/octet-stream" : "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    exchange.getResponseBody().write(bytes);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String patch(String line) {
        return """
                diff --git a/a.txt b/a.txt
                new file mode 100644
                index 0000000..1111111
                --- /dev/null
                +++ b/a.txt
                @@ -0,0 +1 @@
                +%s
                """.formatted(line);
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) throws IOException {
        var workflows = Files.createDirectories(directory.resolve("workflows"));
        Files.writeString(workflows.resolve("simple-3.0.0.yaml"), WORKFLOW);
        registry.add("asf.workflows-dir", workflows::toString);
        registry.add("asf.service-key-file", () -> identities().keyFile(ServiceName.CONTROL_PLANE).toString());
        registry.add("asf.service-public-keys-dir", () -> identities().publicKeys().toString());
        registry.add("asf.users-file", () -> identities().users().toString());
        registry.add("asf.execution-url", () -> "http://localhost:" + EXECUTION.getAddress().getPort());
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcClient jdbc;

    private RunQueue runs;
    private RunAccess access;

    @BeforeEach
    void processes() {
        identities();
        runs = new HttpRunQueue(as(ServiceName.AGENT_WORKER));
        access = new HttpRunAccess(as(ServiceName.TOOL_GATEWAY));
        CONFLICTS.clear();
        mergeMayGoOn = new CountDownLatch(0);
    }

    private RestClient as(ServiceName service) {
        return RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .requestInterceptor(identities().as(service, ServiceName.CONTROL_PLANE))
                .build();
    }

    @Test
    void tasksRunInParallelAndTheirChangeGoesOnAsOne() {
        var id = submit("Three parts");
        assertThat(states(id)).isEmpty();
        plan(id, task("T1"), task("T2"), task("T3", "T1", "T2"));

        var both = claimTasks(id, "T1", "T2");
        assertThat(states(id)).isEqualTo(Map.of("T1", "RUNNING", "T2", "RUNNING", "T3", "WAITING"));
        assertThat(both.get("T1").task().stage()).isEqualTo("implement");
        assertThat(both.get("T1").task().instructions())
                .contains("Your task: T1: Title of T1", "Do T1", "- T2: Title of T2", "- T3: Title of T3")
                .doesNotContain("Do T2");
        // From the commit that was planned on, although nothing was merged.
        var grant = access.find(both.get("T1").token()).orElseThrow();
        assertThat(grant.start().baseCommit()).isEqualTo("abc");
        assertThat(start(both.get("T1"))).isEmpty();

        finish(both.get("T1"), "one");
        awaitState(id, "T1", "DONE");
        assertThat(change(id)).isEqualTo(patch("one"));
        // Its attempts keep their start, whatever was merged meanwhile.
        assertThat(start(both.get("T2"))).isEmpty();

        mergeMayGoOn = new CountDownLatch(1);
        finish(both.get("T2"), "two");
        awaitState(id, "T2", "MERGING");
        // The change of a task alone is nobody's business: not of the download, nor of a later run.
        assertThat(change(id)).isEqualTo(patch("one"));
        assertThat(states(id).get("T3")).isEqualTo("WAITING");
        mergeMayGoOn.countDown();

        var third = claimTasks(id, "T3").get("T3");
        assertThat(change(id)).isEqualTo(patch("merged"));
        assertThat(start(third)).isEqualTo(patch("merged"));
        assertThat(third.previous()).extracting(report -> report.stage()).doesNotContain("implement/T1", "implement/T2");
        assertThat(third.task().instructions()).contains("already in your sandbox");
        finish(third, "all");

        // The work item waited for a pass through the stage, which is assessed and gets a gate like a run.
        var gate = openGate(id);
        assertThat(gate.path("stage").asString()).isEqualTo("implement");
        assertThat(gate.path("evidence").toString()).contains("implement/T1", "implement/T2", "implement/T3");
        var provenance = JSON.readTree(get(auditor, "/work-items/" + id + "/provenance").body());
        assertThat(provenance.path("plan").path("tasks")).hasSize(3);
        assertThat(provenance.path("plan").path("runId").asString()).isNotBlank();
        assertThat(provenance.path("risk").path("runId").isNull()).isTrue();
        assertThat(provenance.path("runs").valueStream().map(run -> run.path("task").asString("")))
                .containsExactlyInAnyOrder("", "T1", "T2", "T3");
        assertThat(journal(id, "PlanCreated")).isEqualTo("{\"tasks\":\"3\"}");
        assertThat(jdbc.sql("select count(*) from governance.audit_entry where work_item_id = ? and detail::text like '%Title of%'")
                        .param(id).query(Integer.class).single())
                .isZero();

        assertThat(post(owner, "/gates/" + gate.path("id").asString() + "/approve",
                                new DecisionRequest("code-owner", gate.path("change").asString(), null)).status())
                .isEqualTo(200);
        var tester = claim(id);
        assertThat(tester.task().agentRole()).isEqualTo("tester");
        assertThat(tester.previous()).extracting(report -> report.stage())
                .containsExactlyInAnyOrder("implement/T1", "implement/T2", "implement/T3");
        assertThat(start(tester)).isEqualTo(patch("all"));

        // Defects go to one Coder with the whole change, and start neither the Planner nor a task.
        runs.finish(tester.runId(), tester.attempt(), new RunResult.DefectsFound(
                "", "They do not fit", null, "{\"output\":\"They do not fit\",\"defectsFound\":true,\"criteria\":[]}"));
        var coder = claim(id);
        assertThat(coder.task().agentRole()).isEqualTo("coder");
        assertThat(coder.task().task()).isNull();
        assertThat(start(coder)).isEqualTo(patch("all"));
        assertThat(states(id).values()).containsOnly("DONE");
        cancel(id);
    }

    @Test
    void aBlockedTaskHoldsNobodyUpAndIsAnsweredWithoutRunningTheOthersAgain() {
        var id = submit("Two parts");
        plan(id, task("T1"), task("T2"));
        var both = claimTasks(id, "T1", "T2");

        runs.finish(both.get("T1").runId(), 1, new RunResult.Failed("Which colour?"));
        awaitState(id, "T1", "BLOCKED");
        assertThat(item(id).path("status").asString()).isEqualTo("IN_PROGRESS");
        assertThat(tasks(id).get(0).path("reason").asString()).isEqualTo("Which colour?");
        finish(both.get("T2"), "two");

        assertThat(awaitStatus(id, "BLOCKED").path("blockedReason").asString())
                .contains("Task T1 (Title of T1): Which colour?");
        assertThat(change(id)).isEqualTo(patch("two"));
        assertThat(post(requester, "/work-items/" + id + "/answer", Map.of("answer", "Blue")).status()).isEqualTo(200);

        var again = claimTasks(id, "T1").get("T1");
        assertThat(again.task().instructions()).contains("Which colour?", "Blue", "already in your sandbox");
        assertThat(start(again)).isEqualTo(patch("two"));
        finish(again, "both");
        openGate(id);
        assertThat(tasks(id).get(1).path("runs")).hasSize(1);
        assertThat(change(id)).isEqualTo(patch("both"));
        cancel(id);
    }

    @Test
    void anAgentResolvesAConflictAndAMarkerThatItLeavesFailsIt() {
        var id = submit("Two parts");
        plan(id, task("T1"), task("T2"));
        var both = claimTasks(id, "T1", "T2");
        finish(both.get("T1"), "one");
        awaitState(id, "T1", "DONE");
        CONFLICTS.addAll(List.of("a.txt", "a.txt"));
        finish(both.get("T2"), "two");

        var resolver = claimTasks(id, "T2").get("T2");
        assertThat(resolver.task().instructions()).contains("- a.txt", "T1: Title of T1", "Your task: T2");
        var grant = access.find(resolver.token()).orElseThrow();
        assertThat(grant.start().merge()).isTrue();
        assertThat(start(resolver)).isEqualTo(patch("one"));
        var merge = access.startingMerge(resolver.token(), resolver.runId(), resolver.attempt()).orElseThrow();
        assertThat(merge.ancestor().size()).isZero();
        assertThat(new String(merge.theirs().bytes(), StandardCharsets.UTF_8)).isEqualTo(patch("two"));
        finish(resolver, "<<<<<<< HEAD");

        assertThat(awaitStatus(id, "BLOCKED").path("blockedReason").asString())
                .contains("Conflict markers are left in a.txt");
        assertThat(change(id)).isEqualTo(patch("one"));
        assertThat(post(requester, "/work-items/" + id + "/retry", Map.of()).status()).isEqualTo(200);

        // The task itself is done: only the merge is tried again, which meets the same conflict.
        var second = claimTasks(id, "T2").get("T2");
        assertThat(access.find(second.token()).orElseThrow().start().merge()).isTrue();
        finish(second, "resolved");
        openGate(id);
        assertThat(change(id)).isEqualTo(patch("resolved"));
        assertThat(tasks(id).get(1).path("runs")).hasSize(3);
        cancel(id);
    }

    /** Whichever comes first, the task is neither lost nor started in the pause, and it starts once afterwards. */
    @Test
    void aPauseAndTheMergeOfADependencyAtTheSameTimeNeitherLoseNorStartTheTask() throws Exception {
        for (int round = 0; round < 8; round++) {
            var id = submit("Two parts, round " + round);
            plan(id, task("T1"), task("T2", "T1"));
            var first = claimTasks(id, "T1").get("T1");
            var delay = ThreadLocalRandom.current().nextInt(200);
            var paused = CompletableFuture.supplyAsync(() -> {
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
                return post(requester, "/work-items/" + id + "/pause", Map.of()).status();
            });
            finish(first, "one");
            assertThat(paused.get()).isEqualTo(200);
            awaitState(id, "T1", "DONE");
            var startedBefore = states(id).get("T2").equals("RUNNING");
            await().during(Duration.ofMillis(300)).until(() ->
                    states(id).get("T2").equals(startedBefore ? "RUNNING" : "WAITING"));

            assertThat(post(requester, "/work-items/" + id + "/resume", Map.of()).status()).isEqualTo(200);

            var second = claimTasks(id, "T2").get("T2");
            await().during(Duration.ofMillis(300)).until(() -> runs.claim().isEmpty());
            assertThat(tasks(id).get(1).path("runs")).hasSize(1);
            finish(second, "both");
            openGate(id);
            cancel(id);
        }
    }

    @Test
    void aCancelStopsEveryTaskAndAMergeThatIsBeingDone() {
        var id = submit("Three parts");
        plan(id, task("T1"), task("T2"), task("T3"));
        var both = claimTasks(id, "T1", "T2");
        finish(both.get("T1"), "one");
        awaitState(id, "T1", "DONE");
        var third = claimTasks(id, "T3").get("T3");
        mergeMayGoOn = new CountDownLatch(1);
        finish(both.get("T2"), "two");
        awaitState(id, "T2", "MERGING");

        cancel(id);

        await().atMost(Duration.ofSeconds(20)).until(() -> access.find(third.token()).isEmpty());
        await().atMost(Duration.ofSeconds(20)).until(() -> jdbc.sql(
                        "select count(*) from agent_execution.task_merge where work_item_id = ? and status = 'PENDING'")
                .param(id).query(Integer.class).single() == 0);
        mergeMayGoOn.countDown();
        await().during(Duration.ofMillis(500)).until(() -> change(id).equals(patch("one")));
        assertThat(runs.claim()).isEmpty();
    }

    @Test
    void aPlanWithACircleBlocksTheWorkAndARetryPlansAgain() {
        var id = submit("Two parts");
        plan(id, task("T1", "T2"), task("T2", "T1"));

        assertThat(awaitStatus(id, "BLOCKED").path("blockedReason").asString()).contains("circle", "T1, T2");
        assertThat(states(id)).isEmpty();
        assertThat(post(requester, "/work-items/" + id + "/retry", Map.of()).status()).isEqualTo(200);

        plan(id, task("T1"));
        claimTasks(id, "T1");
        cancel(id);
    }

    @Test
    void theTasksOfUnknownWorkAreNotFound() {
        assertThat(get(requester, "/work-items/" + UUID.randomUUID() + "/tasks").status()).isEqualTo(404);
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static String task(String id, String... dependsOn) {
        return """
                {"id":"%s","title":"Title of %s","description":"Do %s","dependsOn":[%s],"criteria":[],"areas":[]}"""
                .formatted(id, id, id, dependsOn.length == 0 ? "" : "\"" + String.join("\",\"", dependsOn) + "\"");
    }

    private void plan(UUID id, String... tasks) {
        var run = claim(id);
        assertThat(run.task().agentRole()).isEqualTo("planner");
        assertThat(run.report().type()).isEqualTo("plan");
        var plan = "{\"summary\":\"s\",\"tasks\":[" + String.join(",", tasks) + "]}";
        assertThat(access.openWorkspace(run.runId(), run.attempt())).isTrue();
        runs.finish(run.runId(), run.attempt(), new RunResult.Succeeded("", plan, null, plan));
    }

    private void finish(ClaimedRun run, String line) {
        CHANGES.put(run.runId().value().toString(), line);
        assertThat(access.openWorkspace(run.runId(), run.attempt())).isTrue();
        runs.finish(run.runId(), run.attempt(), new RunResult.Succeeded("", "Done"));
    }

    /** The patch that the attempt starts from, or an empty text. */
    private String start(ClaimedRun run) {
        return new String(
                access.startingChange(run.token(), run.runId(), run.attempt()).orElseThrow().patch().bytes(),
                StandardCharsets.UTF_8);
    }

    private ClaimedRun claim(UUID id) {
        var run = await().atMost(Duration.ofSeconds(20)).until(runs::claim, Optional::isPresent).orElseThrow();
        assertThat(run.task().workItemId().value()).isEqualTo(id);
        return run;
    }

    /** Claims a run of each of these tasks, in any order. */
    private Map<String, ClaimedRun> claimTasks(UUID id, String... expected) {
        var claimed = new LinkedHashMap<String, ClaimedRun>();
        for (int i = 0; i < expected.length; i++) {
            var run = claim(id);
            claimed.put(run.task().task(), run);
        }
        assertThat(claimed).containsOnlyKeys(expected);
        return claimed;
    }

    private UUID submit(String text) {
        var reply = post(requester, "/intents", new IntentRequest("demo", text));
        assertThat(reply.status()).isEqualTo(202);
        return UUID.fromString(JSON.readTree(reply.body()).path("id").asString());
    }

    private void cancel(UUID id) {
        assertThat(post(requester, "/work-items/" + id + "/cancel", Map.of()).status()).isEqualTo(200);
        // So that no later test claims a run of this one.
        await().atMost(Duration.ofSeconds(20)).until(() -> jdbc.sql("""
                        select count(*) from agent_execution.run
                        where work_item_id = ? and status in ('QUEUED', 'RUNNING')""")
                .param(id).query(Integer.class).single() == 0);
    }

    private JsonNode item(UUID id) {
        return JSON.readTree(get(requester, "/work-items/" + id).body());
    }

    private JsonNode tasks(UUID id) {
        return JSON.readTree(get(requester, "/work-items/" + id + "/tasks").body());
    }

    private Map<String, String> states(UUID id) {
        var states = new LinkedHashMap<String, String>();
        tasks(id).forEach(task -> states.put(task.path("id").asString(), task.path("state").asString()));
        return states;
    }

    private void awaitState(UUID id, String task, String state) {
        await().atMost(Duration.ofSeconds(20)).until(() -> state.equals(states(id).get(task)));
    }

    private JsonNode awaitStatus(UUID id, String status) {
        return await().atMost(Duration.ofSeconds(20))
                .until(() -> item(id), item -> item.path("status").asString().equals(status));
    }

    private String change(UUID id) {
        return get(requester, "/work-items/" + id + "/changes").body();
    }

    private JsonNode openGate(UUID id) {
        return await().atMost(Duration.ofSeconds(20))
                .until(
                        () -> JSON.readTree(get(requester, "/work-items/" + id + "/gates").body()).get(0),
                        gate -> gate != null && gate.path("status").asString().equals("OPEN"));
    }

    private String journal(UUID id, String type) {
        return jdbc.sql("select detail::text from governance.audit_entry where work_item_id = ? and type = ?")
                .params(id, type)
                .query(String.class)
                .single();
    }

    private record Reply(int status, String body) {}

    private Reply get(String token, String path) {
        return reply(client(token).get().uri(path));
    }

    private Reply post(String token, String path, Object body) {
        return reply(client(token).post().uri(path).contentType(MediaType.APPLICATION_JSON).body(body));
    }

    private static Reply reply(RestClient.RequestHeadersSpec<?> request) {
        return request.exchange((_, response) -> new Reply(
                response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private RestClient client(String token) {
        return RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .defaultHeader("Authorization", "Bearer " + token)
                .build();
    }
}
