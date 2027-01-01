package dev.asf.controlplane;

import java.time.Instant;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.governance.core.domain.port.MergeSampleRepository;
import dev.asf.governance.core.domain.model.MergeSample;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpServer;
import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.RiskClaim;
import dev.asf.agentexecution.api.RunQueue;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.agentexecution.client.HttpRunQueue;
import dev.asf.governance.rest.GateController.DecisionRequest;
import dev.asf.platform.kernel.RiskTier;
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
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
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

/** An intent becomes a specification, which its requester decides about; the test plays the agents over HTTP. */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "asf.outbox.poll-interval=50ms",
            "asf.agents-dir=../config/agents",
            "asf.policies-dir=../config/policies",
            "asf.quality-file=../config/quality.yaml"
        })
class SpecificationSliceTest {

    private static final String WORKFLOW = """
            workflow: simple
            version: 2.0.0
            feedback-to: implement
            stages:
              - id: specify
                agent: analyst
                gate:
                  return-to: specify
                  approvers: { requester: 0 }
              - id: implement
                agent: coder
              - id: test
                agent: tester
                rework: { stage: implement, max-rounds: 3 }
                gate:
                  return-to: implement
                  approvers: { code-owner: 2 }
            """;

    private static final String REVIEWED = """
            workflow: reviewed
            version: 1.0.0
            stages:
              - id: implement
                agent: coder
              - id: test
                agent: tester
                rework: { stage: implement, max-rounds: 3 }
                exit:
                  checks: [secrets, code, dependencies, tests]
                  fail-on: high
              - id: review
                agent: reviewer
                rework: { stage: implement, max-rounds: 3 }
                exit:
                  fail-on: high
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
    /** Who submits here, and everybody else who may read: none of them can stand in for the requester. */
    private static String requester;

    private static String colleague;
    private static String owner;
    private static String operator;
    private static String auditor;
    private static String guard;

    private static synchronized Identities identities() {
        if (identities == null) {
            identities = Identities.in(directory);
            requester = identities.addUser("ann", "requester", "code-owner");
            colleague = identities.addUser("colleague", "requester");
            owner = identities.addUser("owner", "requester", "code-owner", "security");
            operator = identities.addUser("ops", "operator");
            auditor = identities.addUser("auditor", "auditor");
            guard = identities.addUser("guard", "operator", "security");
        }
        return identities;
    }

    /** Stands in for the execution process, which only names the repositories here. */
    private static final HttpServer EXECUTION = execution();

    private static HttpServer execution() {
        try {
            var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                try (exchange) {
                    var body = "[\"demo\"]".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) throws IOException {
        var workflows = Files.createDirectories(directory.resolve("workflows"));
        Files.writeString(workflows.resolve("simple-2.0.0.yaml"), WORKFLOW);
        // For projects that allow automatic merging: every check that it needs, and a last stage that only judges.
        Files.writeString(workflows.resolve("reviewed-1.0.0.yaml"), REVIEWED);
        registry.add("asf.workflows-dir", workflows::toString);
        registry.add("asf.service-key-file", () -> identities().keyFile(ServiceName.CONTROL_PLANE).toString());
        registry.add("asf.service-public-keys-dir", () -> identities().publicKeys().toString());
        registry.add("asf.users-file", () -> identities().users().toString());
        registry.add("asf.execution-url", () -> "http://localhost:" + EXECUTION.getAddress().getPort());
    }

    @LocalServerPort
    int port;

    @Autowired
    MergeSampleRepository samples;

    @Autowired
    JdbcClient jdbc;

    private RunQueue runs;

    @BeforeEach
    void worker() {
        identities();
        runs = new HttpRunQueue(RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .requestInterceptor(identities().as(ServiceName.AGENT_WORKER, ServiceName.CONTROL_PLANE))
                .build());
    }

    @Test
    void theApiKeepsAutomaticMergingUnlessARequestSaysSomethingAboutIt() {
        var project = new java.util.HashMap<String, Object>(Map.of(
                "key", "shop",
                "name", "Shop",
                "riskClass", "low",
                "workflow", "reviewed@1.0.0",
                "repositories", List.of("demo"),
                "members", List.of("owner"),
                "approvers", Map.of("code-owner", List.of("owner"), "security", List.of("owner")),
                "automaticMerge", Map.of("highestTier", 1)));
        try {
            var refused = post(operator, "/projects", project);
            assertThat(refused.status()).isEqualTo(403);
            assertThat(refused.body()).contains("Allowing automatic merging");

            var created = post(guard, "/projects", project);
            assertThat(created.status()).as(created.body()).isEqualTo(201);
            var stored = JSON.readTree(created.body());
            assertThat(stored.path("automaticMerge").toString())
                    .isEqualTo("{\"enabled\":true,\"highestTier\":1,\"reviewShare\":100}");
            assertThat(stored.path("warnings")).extracting(w -> w.path("message").asString())
                    .contains("Nothing in the repository 'demo' merges without a person: it delivers no pull requests");

            project.remove("automaticMerge");
            project.put("revision", 1);
            project.put("name", "Shop and cart");
            var kept = reply(client(operator).put().uri("/projects/shop").body(project));
            assertThat(kept.status()).as(kept.body()).isEqualTo(200);
            assertThat(JSON.readTree(kept.body()).path("automaticMerge").path("highestTier").asInt()).isEqualTo(1);

            project.put("revision", 2);
            project.put("automaticMerge", Map.of("enabled", false));
            var off = reply(client(operator).put().uri("/projects/shop").body(project));
            assertThat(off.status()).as(off.body()).isEqualTo(200);
            assertThat(JSON.readTree(off.body()).path("automaticMerge").isNull()).isTrue();
        } finally {
            jdbc.sql("truncate project_workflow.project cascade").update();
        }
    }

    @Test
    void automaticMergingIsStoppedByThoseWhoMayAndLiftedOnlyWithTheRoleSecurity() {
        assertThat(JSON.readTree(get(colleague, "/automatic-merging").body()).path("stopped").asBoolean()).isFalse();
        assertThat(post(colleague, "/automatic-merging/stop", Map.of()).status()).isEqualTo(403);
        assertThat(post(auditor, "/automatic-merging/stop", Map.of()).status()).isEqualTo(403);

        assertThat(post(guard, "/automatic-merging/stop", Map.of()).status()).isEqualTo(200);

        var seen = JSON.readTree(get(auditor, "/automatic-merging").body());
        assertThat(seen.path("stopped").asBoolean()).isTrue();
        assertThat(seen.path("actor").asString()).isEqualTo("guard");
        var ofARequester = JSON.readTree(get(colleague, "/automatic-merging").body());
        assertThat(ofARequester.path("stopped").asBoolean()).isTrue();
        assertThat(ofARequester.path("actor").isNull()).isTrue();

        assertThat(post(operator, "/automatic-merging/resume", Map.of("reason", "Fixed")).status()).isEqualTo(403);
        assertThat(post(guard, "/automatic-merging/resume", Map.of()).status()).isEqualTo(400);
        var lifted = post(guard, "/automatic-merging/resume", Map.of("reason", "Fixed"));
        assertThat(lifted.status()).as(lifted.body()).isEqualTo(200);
        assertThat(JSON.readTree(lifted.body()).path("stopped").asBoolean()).isFalse();
    }

    @Test
    void aMergedChangeIsReviewedOnceByACodeOwnerWhoDidNotRequestIt() {
        var id = submit("Round the totals");
        var path = "/work-items/" + id + "/merge-sample";
        assertThat(get(owner, path).status()).isEqualTo(404);
        samples.insertIfAbsent(MergeSample.draw(
                new WorkItemId(id), "default", "ann", "abc", Instant.parse("2026-12-23T10:00:00Z"), true));
        var decision = Map.of("mergeCommit", "abc", "defect", false);

        assertThat(get(owner, "/merge-samples").body()).contains(id.toString(), "\"decidable\":true");
        assertThat(post(colleague, path, decision).status()).isEqualTo(403);
        assertThat(post(requester, path, decision).status()).isEqualTo(403);
        assertThat(post(auditor, path, decision).status()).isEqualTo(403);
        assertThat(post(owner, path, Map.of()).status()).isEqualTo(400);
        assertThat(post(owner, path, Map.of("mergeCommit", "abc", "defect", true)).status()).isEqualTo(400);
        assertThat(post(owner, path, Map.of("mergeCommit", "def", "defect", false)).status()).isEqualTo(409);

        var decided = post(owner, path, decision);
        assertThat(decided.status()).as(decided.body()).isEqualTo(200);
        assertThat(JSON.readTree(decided.body()).path("state").asString()).isEqualTo("PASSED");
        var again = post(owner, path, decision);
        assertThat(again.status()).isEqualTo(409);
        assertThat(get(owner, "/merge-samples").body()).isEqualTo("[]");
        cancel(id);
    }

    @Test
    void onlyTheRequesterSeesTheGateInTheirListAndDecidesIt() {
        var id = submit("Round the totals");
        assertThat(specifications(requester, id)).isEmpty();
        specify(claim(id, "analyst"), specification("Totals are rounded", "AC-1", "AC-2"));

        var gate = openGate(id);
        assertThat(gate.path("subject").asString()).isEqualTo("SPECIFICATION");
        assertThat(gate.path("requiredRoles").toString()).isEqualTo("[\"requester\"]");
        assertThat(gate.path("evidence").toString())
                .contains("\"check\":\"SPECIFICATION\"", "Version 1", "\"check\":\"ASSUMPTION\"", "Totals are in euros");
        var version = specifications(requester, id).get(0);
        assertThat(gate.path("change").asString()).isEqualTo(version.path("change").asString());

        // The list, the gate and the decision say the same to everybody.
        for (var other : List.of(colleague, owner, operator, auditor)) {
            assertThat(listed(other, id)).isNull();
            var decidable = gate(other, gate).path("decidable");
            assertThat(decidable.path("roles").size()).isZero();
            assertThat(decidable.path("reason").asString()).contains("Only the person who requested this work");
        }
        for (var other : List.of(colleague, owner, operator)) {
            for (var decision : List.of("approve", "request-changes")) {
                var refused = decide(other, gate, decision, "requester", version, "No");
                assertThat(refused.status()).isEqualTo(403);
                assertThat(refused.body()).contains("Only the person who requested this work");
            }
        }
        assertThat(decide(auditor, gate, "approve", "requester", version, null).status()).isEqualTo(403);
        assertThat(listed(requester, id).path("subject").asString()).isEqualTo("SPECIFICATION");
        assertThat(gate(requester, gate).path("decidable").path("roles").toString()).isEqualTo("[\"requester\"]");
        assertThat(runs.claim()).isEmpty();

        assertThat(decide(requester, gate, "approve", "requester", version, null).status()).isEqualTo(200);

        var coder = claim(id, "coder");
        assertThat(coder.task().instructions())
                .contains("Round the totals", "The requester approved this specification", "- AC-2: It works for AC-2");
        assertThat(coder.previous()).isEmpty();
        assertThat(listed(requester, id)).isNull();
        var decision = gate(auditor, gate).path("decisions").get(0);
        assertThat(decision.path("approver").asString()).isEqualTo("ann");
        assertThat(decision.path("change").asString()).isEqualTo(version.path("change").asString());
        end(id, coder);
    }

    @Test
    void anUnclearIntentIsBlockedWithItsQuestionsUntilAPersonAnswers() {
        var id = submit("Make it better");
        var analyst = claim(id, "analyst");
        runs.finish(analyst.runId(), analyst.attempt(), new RunResult.Failed("1. Better for whom?\n2. By when?"));

        var blocked = awaitStatus(id, "BLOCKED");
        assertThat(blocked.path("blockedReason").asString()).contains("1. Better for whom?", "2. By when?");
        assertThat(specifications(requester, id)).isEmpty();
        assertThat(runs.claim()).isEmpty();

        assertThat(post(requester, "/work-items/" + id + "/answer", Map.of("answer", "For auditors, today"))
                        .status())
                .isEqualTo(200);

        var again = claim(id, "analyst");
        assertThat(again.task().instructions()).contains("1. Better for whom?", "For auditors, today");
        specify(again, specification("Auditors see more", "AC-1"));
        openGate(id);
        assertThat(specifications(requester, id)).hasSize(1);
        cancel(id);
    }

    @Test
    void showsEveryVersionWithItsApprovalAlsoWhenTwoHaveTheSameText() throws IOException {
        var id = submit("Round the totals");
        var same = specification("Totals are rounded", "AC-1");
        specify(claim(id, "analyst"), same);
        var first = openGate(id);
        var stale = specifications(requester, id).get(0);
        assertThat(decide(requester, first, "request-changes", "requester", stale, "Say which way").status())
                .isEqualTo(200);

        var second = claim(id, "analyst");
        assertThat(second.task().instructions())
                .contains("your last version of the specification", "- AC-1: It works for AC-1", "Say which way");
        specify(second, same);
        var gate = openGate(id);
        assertThat(gate.path("id")).isNotEqualTo(first.path("id"));
        assertThat(specifications(auditor, id)).allSatisfy(version ->
                assertThat(version.path("approvedBy").isNull()).isTrue());
        assertThat(decide(requester, gate, "approve", "requester", stale, null).status()).isEqualTo(200);

        var coder = claim(id, "coder");
        var versions = specifications(auditor, id);
        assertThat(versions).extracting(v -> v.path("version").asInt()).containsExactly(1, 2);
        assertThat(versions).extracting(v -> v.path("change").asString()).containsOnly(stale.path("change").asString());
        assertThat(versions.get(0).path("approvedBy").isNull()).isTrue();
        assertThat(versions.get(1).path("approvedBy").asString()).isEqualTo("ann");
        assertThat(versions.get(1).path("approvedAt").asString()).isNotBlank();
        assertThat(versions.get(1).path("coverage").isNull()).isTrue();
        assertThat(versions.get(1).path("runId").asString()).isEqualTo(second.runId().value().toString());

        // The provenance names each version with the run that wrote it.
        var provenance = JSON.readTree(get(auditor, "/work-items/" + id + "/provenance").body());
        var written = provenance.path("runs").valueStream()
                .filter(run -> run.path("agentRole").asString().equals("analyst"))
                .map(run -> run.path("artifacts").get(0).path("type").asString() + " "
                        + run.path("artifacts").get(0).path("sha256").asString())
                .toList();
        assertThat(written).hasSize(2).containsOnly("specification " + stale.path("change").asString());
        end(id, coder);
    }

    @Test
    void aDecisionThatNamesAnEarlierVersionIsRefused() {
        var id = submit("Round the totals");
        specify(claim(id, "analyst"), specification("One", "AC-1"));
        var earlier = specifications(requester, id).get(0);
        decide(requester, openGate(id), "request-changes", "requester", earlier, "Another");
        specify(claim(id, "analyst"), specification("Two", "AC-1"));
        var gate = openGate(id);

        var refused = decide(requester, gate, "approve", "requester", earlier, null);

        assertThat(refused.status()).isEqualTo(409);
        assertThat(gate(requester, gate).path("status").asString()).isEqualTo("OPEN");
        cancel(id);
        await().atMost(Duration.ofSeconds(20))
                .until(() -> gate(requester, gate).path("status").asString().equals("WITHDRAWN"));
    }

    @Test
    void anOpenCriterionNeedsAttentionAtTheGateOfTheChangeAndHoldsNothing() throws IOException {
        var id = submit("Round the totals");
        specify(claim(id, "analyst"), specification("Totals are rounded", "AC-1", "AC-2", "AC-3"));
        approve(id);
        var coder = claim(id, "coder");
        runs.finish(coder.runId(), coder.attempt(), new RunResult.Succeeded(
                "", "Rounded", new RiskClaim(new RiskTier(2), "It is about money"), null));
        var tester = claim(id, "tester");
        assertThat(tester.report().version()).isEqualTo("4.0.0");
        var report = """
                {"output":"Tested.","defectsFound":false,"criteria":[
                 {"id":"AC-1","covered":true,"tests":["RoundingTest.halves"],"reason":""},
                 {"id":"AC-2","covered":false,"tests":[],"reason":"no fixture"},
                 {"id":"AC-9","covered":true,"tests":["OtherTest"],"reason":""}]}""";
        runs.finish(tester.runId(), tester.attempt(), new RunResult.Succeeded("", "Tested.", null, report));

        var gate = openGate(id);
        assertThat(gate.path("subject").asString()).isEqualTo("CHANGE");
        var criteria = gate.path("evidence").valueStream()
                .filter(check -> check.path("check").asString().equals("CRITERION"))
                .collect(Collectors.toMap(
                        check -> check.path("subject").asString(), check -> check.path("mark").asString()));
        assertThat(criteria)
                .isEqualTo(Map.of("AC-1", "PASSED", "AC-2", "ATTENTION", "AC-3", "ATTENTION"));
        var shown = specifications(colleague, id);
        assertThat(shown.getFirst().path("coverage").path("agentRole").asString()).isEqualTo("tester");
        assertThat(shown.getFirst().path("coverage").path("criteria").valueStream()
                        .map(c -> c.path("id").asString() + " " + c.path("state").asString()))
                .containsExactly("AC-1 COVERED", "AC-2 NOT_COVERED", "AC-3 NOT_REPORTED");
        assertThat(shape(JSON.valueToTree(shown))).isEqualTo(shape(readme("GET /work-items/{id}/specifications")));

        // The requester approved the specification, and decides nothing about the code, with the role as well.
        var refused = decide(requester, gate, "approve", "code-owner", gate, null);
        assertThat(refused.status()).isEqualTo(403);
        assertThat(refused.body()).contains("You requested this work");
        assertThat(decide(owner, gate, "approve", "code-owner", gate, null).status()).isEqualTo(200);
        awaitStatus(id, "DONE");
    }

    @Test
    void aSpecificationWithoutCriteriaIsNotAccepted() {
        var id = submit("Round the totals");

        specify(claim(id, "analyst"), specification("Totals are rounded"));

        assertThat(awaitStatus(id, "BLOCKED").path("blockedReason").asString()).contains("no acceptance criterion");
        assertThat(specifications(requester, id)).isEmpty();
        cancel(id);
    }

    @Test
    void saysThatAWorkItemIsUnknown() {
        assertThat(get(requester, "/work-items/" + UUID.randomUUID() + "/specifications").status()).isEqualTo(404);
    }

    @Test
    void aGateFromBeforeSpecificationsIsAboutAChange() {
        var id = submit("Round the totals");
        var run = claim(id, "analyst");
        var gate = UUID.randomUUID();
        // As the previous release inserts it, without the new column.
        jdbc.sql("""
                        insert into governance.gate (id, work_item_id, stage, run_id, requester, tier, required_roles,
                            change_digest, evidence, opened_at, status)
                        values (?, ?, 'test', ?, 'ann', 2, 'code-owner', 'digest',
                            '{"tier":{"level":2},"reasons":[],"items":[]}', now(), 'OPEN')""")
                .params(gate, id, run.runId().value())
                .update();

        var shown = JSON.readTree(get(requester, "/gates/" + gate).body());

        assertThat(shown.path("subject").asString()).isEqualTo("CHANGE");
        assertThat(shown.path("decidable").path("reason").asString()).contains("You requested this work");
        end(id, run);
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static String specification(String summary, String... ids) {
        return """
                {"summary":"%s","criteria":[%s],"assumptions":["Totals are in euros"],"outOfScope":["Taxes"],
                 "designNotes":""}"""
                .formatted(
                        summary,
                        java.util.Arrays.stream(ids)
                                .map(id -> "{\"id\":\"%s\",\"text\":\"It works for %s\"}".formatted(id, id))
                                .collect(Collectors.joining(",")));
    }

    private void specify(ClaimedRun run, String specification) {
        runs.finish(run.runId(), run.attempt(), new RunResult.Succeeded("", specification, null, specification));
    }

    private void approve(UUID id) {
        var gate = openGate(id);
        assertThat(decide(requester, gate, "approve", "requester", gate, null).status()).isEqualTo(200);
    }

    private UUID submit(String text) {
        var reply = post(requester, "/intents", new IntentRequest("demo", text));
        assertThat(reply.status()).isEqualTo(202);
        return UUID.fromString(JSON.readTree(reply.body()).path("id").asString());
    }

    private ClaimedRun claim(UUID workItemId, String role) {
        var run = await().atMost(Duration.ofSeconds(20)).until(runs::claim, Optional::isPresent).orElseThrow();
        assertThat(run.task().workItemId().value()).isEqualTo(workItemId);
        assertThat(run.task().agentRole()).isEqualTo(role);
        return run;
    }

    /** So that no later test claims a run of this one. */
    private void end(UUID id, ClaimedRun run) {
        runs.finish(run.runId(), run.attempt(), new RunResult.Failed("stop here"));
        awaitStatus(id, "BLOCKED");
        cancel(id);
    }

    private void cancel(UUID id) {
        assertThat(post(requester, "/work-items/" + id + "/cancel", Map.of()).status()).isEqualTo(200);
    }

    private List<JsonNode> specifications(String token, UUID id) {
        var reply = get(token, "/work-items/" + id + "/specifications");
        assertThat(reply.status()).isEqualTo(200);
        return JSON.readTree(reply.body()).valueStream().toList();
    }

    private JsonNode openGate(UUID id) {
        return await().atMost(Duration.ofSeconds(20))
                .until(
                        () -> JSON.readTree(get(requester, "/work-items/" + id + "/gates").body()).get(0),
                        gate -> gate != null && gate.path("status").asString().equals("OPEN"));
    }

    private JsonNode gate(String token, JsonNode gate) {
        return JSON.readTree(get(token, "/gates/" + gate.path("id").asString()).body());
    }

    private JsonNode listed(String token, UUID id) {
        return JSON.readTree(get(token, "/gates").body()).valueStream()
                .filter(gate -> gate.path("workItemId").asString().equals(id.toString()))
                .findFirst()
                .orElse(null);
    }

    /** {@code named} is what the decision is about: a specification or a gate. */
    private Reply decide(
            String token, JsonNode gate, String decision, String role, JsonNode named, String comment) {
        return post(
                token,
                "/gates/" + gate.path("id").asString() + "/" + decision,
                new DecisionRequest(role, named.path("change").asString(), comment));
    }

    private JsonNode awaitStatus(UUID id, String status) {
        return await().atMost(Duration.ofSeconds(20))
                .until(
                        () -> JSON.readTree(get(requester, "/work-items/" + id).body()),
                        item -> item.path("status").asString().equals(status));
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
                .defaultHeaders(headers -> headers.setBearerAuth(token))
                .build();
    }

    /** The JSON block that follows the marker of this example. */
    private static JsonNode readme(String example) throws IOException {
        var readme = Files.readString(Path.of("../README.md"));
        var marker = readme.indexOf("<!-- example: " + example + " -->");
        assertThat(marker).as(example).isNotNegative();
        var start = readme.indexOf("```json", marker) + "```json".length();
        return JSON.readTree(readme.substring(start, readme.indexOf("```", start)));
    }

    /** The names of the fields, and of those within them; of a list, those of its first element. */
    private static String shape(JsonNode node) {
        if (node.isArray()) {
            return node.isEmpty() || !node.get(0).isObject() ? "[]" : "[" + shape(node.get(0)) + "]";
        }
        if (!node.isObject()) {
            return "";
        }
        return node.propertyNames().stream()
                .sorted()
                .map(name -> name + shape(node.get(name)))
                .collect(Collectors.joining(",", "{", "}"));
    }
}
