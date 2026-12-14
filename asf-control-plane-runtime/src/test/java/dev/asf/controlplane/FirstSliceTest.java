package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.DefectsFound;
import dev.asf.agentexecution.api.ModelCallUsage;
import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunCosts;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.agentexecution.api.RunQueue;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.agentexecution.api.UsageLedger;
import dev.asf.agentexecution.client.HttpRunAccess;
import dev.asf.agentexecution.client.HttpRunQueue;
import dev.asf.agentexecution.client.HttpUsageLedger;
import dev.asf.governance.api.BudgetCheck;
import dev.asf.governance.api.BudgetGuard;
import dev.asf.governance.client.HttpBudgetGuard;
import dev.asf.orchestrator.dbos.WorkflowStarter;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.platform.security.ServiceName;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.http.HttpMethod;
import org.springframework.beans.factory.annotation.Qualifier;
import java.util.stream.Collectors;
import java.util.Set;
import java.util.Map;
import java.time.Clock;
import dev.asf.platform.security.TokenIssuer;
import dev.asf.platform.security.BearerTokenInterceptor;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.CompiledWorkflow.Rework;
import dev.asf.projectworkflow.api.CompiledWorkflow.Stage;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.agentexecution.rest.UsageController;
import dev.asf.workmanagement.api.IntentReceived;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.rest.WorkItemController.AnswerRequest;
import dev.asf.workmanagement.rest.WorkItemController.IntentRequest;
import dev.asf.workmanagement.rest.WorkItemController.WorkItemResponse;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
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
import tools.jackson.databind.json.JsonMapper;

/** Drives the control plane over HTTP, with the test in the role of the agent worker. */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "asf.outbox.poll-interval=50ms",
            "asf.outbox.cleanup-interval=100ms",
            "asf.run-lease=1s",
            "asf.run-max-attempts=2",
            "asf.workflows-dir=../config/workflows",
            "asf.agents-dir=../config/agents"
        })
class FirstSliceTest {

    private static final Duration LEASE = Duration.ofMillis(1100);

    /** As a bean, the database outlives the application that uses it. */
    @TestConfiguration
    static class Database {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17-alpine");
        }
    }

    /** Stands in for the execution process: it names the repositories and can do nothing else. */
    static final HttpServer EXECUTION = execution();

    static volatile boolean executionDown;

    private static HttpServer execution() {
        try {
            var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                try (exchange) {
                    if (executionDown || !exchange.getRequestURI().getPath().equals("/repositories")) {
                        exchange.sendResponseHeaders(503, -1);
                        return;
                    }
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

    @TempDir
    static Path directory;

    private static Identities identities;
    private static String operatorToken;
    private static String requesterToken;

    private static synchronized Identities identities() {
        if (identities == null) {
            identities = Identities.in(directory);
            operatorToken = identities.addUser("requester", "operator");
            requesterToken = identities.addUser("colleague", "requester");
        }
        return identities;
    }

    @DynamicPropertySource
    static void identitySettings(DynamicPropertyRegistry registry) {
        registry.add("asf.service-key-file", () -> identities().keyFile(ServiceName.CONTROL_PLANE).toString());
        registry.add("asf.service-public-keys-dir", () -> identities().publicKeys().toString());
        registry.add("asf.users-file", () -> identities().users().toString());
    }

    @DynamicPropertySource
    static void executionUrl(DynamicPropertyRegistry registry) {
        registry.add("asf.execution-url", () -> "http://localhost:" + EXECUTION.getAddress().getPort());
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    JsonMapper json;

    @Autowired
    WorkflowStarter starter;

    @Autowired
    WorkItemApi workItems;

    @Autowired
    RunCosts costs;

    @Autowired
    Workflows workflows;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mappings;

    private RestClient http;
    private RunQueue runs;
    private RunAccess access;
    private UsageLedger ledger;
    private BudgetGuard guard;

    @BeforeEach
    void client() {
        http = RestClient.builder()
                .baseUrl(url())
                .defaultHeaders(headers -> headers.setBearerAuth(operatorToken))
                .build();
        runs = new HttpRunQueue(as(ServiceName.AGENT_WORKER));
        access = new HttpRunAccess(as(ServiceName.TOOL_GATEWAY));
        ledger = new HttpUsageLedger(as(ServiceName.LLM_GATEWAY));
        guard = new HttpBudgetGuard(as(ServiceName.LLM_GATEWAY));
    }

    private String url() {
        return "http://localhost:" + port;
    }

    /** Calls as {@code service}, but signed with the key of another. */
    private RestClient as(ServiceName service, Path keyFile) {
        var issuer = TokenIssuer.read(service, keyFile, Clock.systemUTC());
        return RestClient.builder()
                .baseUrl(url())
                .requestInterceptor(
                        new BearerTokenInterceptor(issuer, ServiceName.CONTROL_PLANE, Clock.systemUTC()))
                .build();
    }

    /** Calls the control plane as this service. */
    private RestClient as(ServiceName service) {
        return RestClient.builder()
                .baseUrl(url())
                .requestInterceptor(identities().as(service, ServiceName.CONTROL_PLANE))
                .build();
    }

    private RestClient asUser(String token) {
        return RestClient.builder()
                .baseUrl(url())
                .defaultHeaders(headers -> headers.setBearerAuth(token))
                .build();
    }

    /** Who may do what, as the design of the authentication says. */
    private static final Map<String, Set<String>> ALLOWED = allowed();

    private static Map<String, Set<String>> allowed() {
        var worker = Set.of("agent-worker");
        var tools = Set.of("tool-gateway");
        var model = Set.of("llm-gateway");
        var users = Set.of("requester", "operator");
        var operators = Set.of("operator");
        return Map.ofEntries(
                Map.entry("POST /runs/claim", worker),
                Map.entry("PUT /runs/{id}/attempts/{attempt}/lease", worker),
                Map.entry("POST /runs/{id}/attempts/{attempt}/succeeded", worker),
                Map.entry("POST /runs/{id}/attempts/{attempt}/failed", worker),
                Map.entry("POST /runs/{id}/attempts/{attempt}/defects-found", worker),
                Map.entry("POST /run-grants", tools),
                Map.entry("PUT /runs/{id}/attempts/{attempt}/workspace", tools),
                Map.entry("PUT /runs/{id}/model-calls/{callId}", model),
                Map.entry("POST /runs/{id}/budget-checks", model),
                Map.entry("POST /intents", users),
                Map.entry("GET /repositories", users),
                Map.entry("GET /work-items/{id}", users),
                Map.entry("GET /work-items/{id}/changes", users),
                Map.entry("GET /work-items/{id}/usage", users),
                Map.entry("GET /work-items/{id}/budget", users),
                Map.entry("POST /work-items/{id}/answer", users),
                Map.entry("POST /work-items/{id}/retry", users),
                Map.entry("POST /work-items/{id}/cancel", users),
                Map.entry("POST /work-items/{id}/pause", users),
                Map.entry("POST /work-items/{id}/resume", users),
                Map.entry("PUT /work-items/{id}/budget", operators),
                Map.entry("GET /events/failed", operators),
                Map.entry("POST /events/{eventId}/replay", operators));
    }

    /** The status of an operation on things that do not exist, with a body that asks for nothing. */
    private static int status(RestClient client, String operation) {
        var parts = operation.split(" ");
        var request = client.method(HttpMethod.valueOf(parts[0]))
                .uri(parts[1].replace("{attempt}", "1")
                        .replaceAll("\\{[a-zA-Z]+}", "00000000-0000-0000-0000-000000000001"));
        if (!parts[0].equals("GET")) {
            request.contentType(MediaType.APPLICATION_JSON).body("{}");
        }
        return request.exchange((_, response) -> response.getStatusCode().value());
    }

    @Test
    void everyMappingHasARule() {
        var mapped = mappings.getHandlerMethods().keySet().stream()
                .flatMap(mapping -> mapping.getPathPatternsCondition().getPatternValues().stream()
                        .filter(path -> !path.equals("/error"))
                        .flatMap(path -> mapping.getMethodsCondition().getMethods().stream()
                                .map(method -> method + " " + path)))
                .collect(Collectors.toSet());

        assertThat(mapped).isEqualTo(ALLOWED.keySet());
    }

    @Test
    void opensEachOperationOnlyToItsCallers() {
        var callers = Map.of(
                "requester", asUser(requesterToken),
                "operator", asUser(operatorToken),
                "agent-worker", as(ServiceName.AGENT_WORKER),
                "tool-gateway", as(ServiceName.TOOL_GATEWAY),
                "llm-gateway", as(ServiceName.LLM_GATEWAY));

        ALLOWED.forEach((operation, allowed) -> callers.forEach((caller, client) -> {
            if (allowed.contains(caller)) {
                assertThat(status(client, operation)).as(caller + " " + operation).isNotIn(401, 403);
            } else {
                assertThat(status(client, operation)).as(caller + " " + operation).isEqualTo(403);
            }
        }));
    }

    @Test
    void refusesCallersThatItCannotIdentifyWithoutAnyEffect() {
        var before = countWorkItems();
        var strangers = List.of(
                RestClient.create(url()),
                asUser("asf_" + "0".repeat(64)),
                asUser("not.a.token"),
                // The execution process has no business here, and its key is not known.
                as(ServiceName.EXECUTION, identities().keyFile(ServiceName.AGENT_WORKER)));

        for (var stranger : strangers) {
            ALLOWED.keySet().forEach(operation ->
                    assertThat(status(stranger, operation)).as(operation).isEqualTo(401));
            var submitted = reply(stranger.post().uri("/intents").body(new IntentRequest("demo", "Do it")));
            assertThat(submitted.status()).isEqualTo(401);
        }
        assertThat(countWorkItems()).isEqualTo(before);
    }

    @Test
    void recordsTheAuthenticatedUserAsTheRequester() {
        var response = asUser(requesterToken)
                .post()
                .uri("/intents")
                .body(Map.of("requester", "somebody else", "repository", "demo", "text", "Forge my name"))
                .retrieve()
                .body(WorkItemResponse.class);

        assertThat(jdbc.sql("""
                        select i.requester from work_management.intent i
                        join work_management.work_item w on w.intent_id = i.id where w.id = ?""")
                        .param(response.id())
                        .query(String.class)
                        .single())
                .isEqualTo("colleague");
        var run = claim(response.id());
        runs.finish(run.runId(), run.attempt(), new RunResult.Failed("stop here"));
        awaitStatus(response.id(), "BLOCKED");
    }

    @Test
    void letsARequesterWorkOnTheWorkOfOthersButOnlyAnOperatorChangeItsBudget() {
        var colleague = asUser(requesterToken);
        var id = submit("Raise my budget");
        var run = claim(id);
        runs.finish(run.runId(), run.attempt(), new RunResult.Failed("Which service?"));
        awaitStatus(id, "BLOCKED");
        var budget = "{\"workItemBudgetUsd\":100,\"runBudgetUsd\":10}";
        var before = http.get().uri("/work-items/{id}/budget", id).retrieve().body(String.class);

        assertThat(reply(colleague.put()
                                .uri("/work-items/{id}/budget", id)
                                .contentType(MediaType.APPLICATION_JSON)
                                .body(budget))
                        .status())
                .isEqualTo(403);
        assertThat(http.get().uri("/work-items/{id}/budget", id).retrieve().body(String.class))
                .isEqualTo(before);
        assertThat(setBudget(id, budget).status()).isEqualTo(200);
        assertThat(http.get().uri("/work-items/{id}/budget", id).retrieve().body(String.class))
                .isNotEqualTo(before);

        assertThat(reply(colleague.post()
                                .uri("/work-items/{id}/answer", id)
                                .body(new AnswerRequest("The billing service")))
                        .status())
                .isEqualTo(200);
        var answered = claim(id);
        runs.finish(answered.runId(), answered.attempt(), new RunResult.Failed("stop here"));
        awaitStatus(id, "BLOCKED");
    }

    @Test
    void findsTheBuiltInWorkflow() {
        assertThat(workflows.find(new WorkflowRef("simple", "1.0.0")))
                .contains(new CompiledWorkflow(
                        "simple",
                        "1.0.0",
                        List.of(
                                new Stage("implement", "coder"),
                                new Stage("test", "tester", new Rework("implement", 3)))));
        assertThat(workflows.find(new WorkflowRef("simple", "9.0.0"))).isEmpty();
    }

    @Test
    void showsTheWorkflowVersionOfAWorkItemAlsoOfOneFromBeforeItWasRecorded() {
        var id = submit("Show the version");
        var run = claim(id);
        assertThat(awaitStatus(id, "IN_PROGRESS").workflow()).isEqualTo("simple@1.0.0");
        runs.finish(run.runId(), run.attempt(), new RunResult.Failed("stop here"));
        awaitStatus(id, "BLOCKED");

        // As the previous release inserts it, without the new columns.
        var earlier = UUID.randomUUID();
        jdbc.sql("""
                        insert into work_management.work_item (id, intent_id, repository, description, status)
                        select ?, intent_id, repository, description, 'RECEIVED' from work_management.work_item
                        where id = ?""")
                .params(earlier, id)
                .update();

        assertThat(http.get().uri("/work-items/{id}", earlier).retrieve().body(String.class))
                .contains("\"workflow\":\"simple@1.0.0\"");
    }

    @Test
    void rejectsAnIntentForAnUnknownRepository() {
        var before = countWorkItems();

        var response = post("missing");

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body()).contains("repository: 'missing' is not configured");
        assertThat(countWorkItems()).isEqualTo(before);
    }

    @Test
    void listsTheRepositories() {
        assertThat(http.get().uri("/repositories").retrieve().body(String[].class)).containsExactly("demo");
    }

    @Test
    void refusesIntentsWhileTheExecutionProcessCannotBeAsked() {
        var before = countWorkItems();
        executionDown = true;
        try {
            assertThat(post("demo").status()).isEqualTo(503);
            Integer listing = http.get()
                    .uri("/repositories")
                    .exchange((_, response) -> response.getStatusCode().value());
            assertThat(listing).isEqualTo(503);
            assertThat(countWorkItems()).isEqualTo(before);
        } finally {
            executionDown = false;
        }
    }

    @Test
    void listsAnEventThatWasSetAsideAndReplaysIt() {
        // As the relay leaves it after the last attempt, inserted in one step so that it is never pending.
        var workItem = UUID.randomUUID();
        var event = UUID.randomUUID();
        var intent = UUID.randomUUID();
        jdbc.sql("""
                        insert into work_management.intent (id, channel, requester, repository, text, received_at)
                        values (?, 'api', 'requester', 'demo', 'Replay me', now())""")
                .param(intent)
                .update();
        jdbc.sql("""
                        insert into work_management.work_item (id, intent_id, repository, description, status)
                        values (?, ?, 'demo', 'Replay me', 'RECEIVED')""")
                .params(workItem, intent)
                .update();
        jdbc.sql("""
                        insert into platform.outbox (event_id, type, payload, attempts, last_error, failed_at)
                        values (?, 'IntentReceived', ?::jsonb, 20, 'broken', now())""")
                .params(event, json.writeValueAsString(new IntentReceived(new WorkItemId(workItem))))
                .update();

        assertThat(http.get().uri("/events/failed").retrieve().body(String.class))
                .contains(event.toString(), "IntentReceived", workItem.toString(), "\"error\":\"broken\"");

        assertThat(reply(http.post().uri("/events/{id}/replay", event)).status()).isEqualTo(202);

        var run = claim(workItem);
        assertThat(reply(http.post().uri("/events/{id}/replay", event)).status()).isEqualTo(409);
        assertThat(reply(http.post().uri("/events/{id}/replay", UUID.randomUUID())).status())
                .isEqualTo(404);
        runs.finish(run.runId(), run.attempt(), new RunResult.Failed("stop here"));
        awaitStatus(workItem, "BLOCKED");
    }

    @Test
    void removesAnExpiredEventOnSchedule() {
        var event = UUID.randomUUID();
        jdbc.sql("""
                        insert into platform.outbox (event_id, type, payload, published_at)
                        values (?, 'Expired', '{}', now() - interval '31 days')""")
                .param(event)
                .update();

        await().atMost(Duration.ofSeconds(10))
                .until(() -> jdbc.sql("select count(*) from platform.outbox where event_id = ?")
                                .param(event)
                                .query(Long.class)
                                .single()
                        == 0);
    }

    record Reply(int status, String body) {}

    private Reply post(String repository) {
        return reply(http.post().uri("/intents").body(new IntentRequest(repository, "Do it")));
    }

    private long countWorkItems() {
        return jdbc.sql("select count(*) from work_management.work_item").query(Long.class).single();
    }

    @Test
    void deliversAnIntentThroughAllStages() {
        var id = submit("Add a health endpoint");

        var implement = claim(id);
        assertThat(implement.task().agentRole()).isEqualTo("coder");
        assertThat(implement.task().instructions()).isEqualTo("Add a health endpoint");
        assertThat(implement.previous()).isEmpty();
        runs.finish(implement.runId(), implement.attempt(), new RunResult.Succeeded("Wrote it", "class Health {}"));

        var test = claim(id);
        assertThat(test.previous()).containsExactly(new StageOutput("implement", "coder", "class Health {}", false));
        runs.finish(test.runId(), test.attempt(), new RunResult.Succeeded("Checked it", "ok"));

        assertThat(awaitStatus(id, "DONE").stage()).isEqualTo("test");
    }

    @Test
    void aTokenIsValidOnlyForTheCurrentAttempt() throws Exception {
        var id = submit("Use some tools");
        var first = claim(id);
        assertThat(access.find(first.token()).orElseThrow())
                .isEqualTo(new RunGrant(first.runId(), 1, "coder", "demo", null, false));

        Thread.sleep(LEASE);
        assertThat(access.find(first.token())).isEmpty();
        var second = claim(id);
        assertThat(access.find(first.token())).isEmpty();
        assertThat(access.openWorkspace(first.runId(), first.attempt())).isFalse();
        assertThat(access.openWorkspace(second.runId(), second.attempt())).isTrue();
        assertThat(access.find(second.token()).orElseThrow().workspaceOpened()).isTrue();
        assertThat(jdbc.sql("select token_hash from agent_execution.run where id = ?")
                        .param(second.runId().value())
                        .query(String.class)
                        .single())
                .isNotEqualTo(second.token());

        runs.finish(second.runId(), second.attempt(), new RunResult.Failed("enough"));
        assertThat(access.find(second.token())).isEmpty();
        awaitStatus(id, "BLOCKED");
    }

    @Test
    void blocksTheWorkItemWhenARunFails() {
        var id = submit("Something vague");
        var run = claim(id);

        runs.finish(run.runId(), run.attempt(), new RunResult.Failed("Which service?"));

        assertThat(awaitStatus(id, "BLOCKED").blockedReason()).isEqualTo("Stage 'implement' failed: Which service?");
    }

    @Test
    void storesARunThatReportsDefectsWithItsFindings() {
        var id = submit("Report a defect");
        var implement = claim(id);
        runs.finish(implement.runId(), implement.attempt(), new RunResult.Succeeded("Wrote it", "class Health {}"));
        var test = claim(id);
        // Holds the rework back, so that no run is left in the queue for another test.
        act(id, "pause");

        runs.finish(test.runId(), test.attempt(), new RunResult.DefectsFound("It is wrong", "No status code"));

        assertThat(jdbc.sql("select status, result, output from agent_execution.run where id = ?")
                        .param(test.runId().value())
                        .query()
                        .singleRow())
                .containsEntry("status", "DEFECTS_FOUND")
                .containsEntry("result", "It is wrong")
                .containsEntry("output", "No status code");
        act(id, "cancel");
        awaitStatus(id, "CANCELLED");
    }

    @Test
    void returnsDefectsToTheCoderUntilTheRoundsAreUsedUpAndAgainAfterAnAnswer() {
        var id = submit("Add a health endpoint");
        succeed(claim(id), "first attempt");

        var test = claim(id);
        findDefects(test, "defect 1");

        var rework = claim(id);
        assertThat(rework.task().stage()).isEqualTo("implement");
        assertThat(rework.task().agentRole()).isEqualTo("coder");
        assertThat(rework.previous())
                .containsExactly(
                        new StageOutput("implement", "coder", "first attempt", false),
                        new StageOutput("test", "tester", "defect 1", true));
        redeliverDefects(id, test.runId(), "defect 1");
        succeed(rework, "second attempt");

        var again = claim(id);
        assertThat(again.task().stage()).isEqualTo("test");
        assertThat(again.previous())
                .extracting(StageOutput::output)
                .containsExactly("first attempt", "defect 1", "second attempt");
        assertThat(reworkRounds(id)).isEqualTo(1);
        findDefects(again, "defect 2");
        for (int round = 2; round <= 3; round++) {
            succeed(claim(id), "attempt " + (round + 1));
            findDefects(claim(id), "defect " + (round + 1));
        }

        assertThat(awaitStatus(id, "BLOCKED").blockedReason())
                .isEqualTo("Stage 'test' still found defects after 3 rework rounds:\n\ndefect 4");
        assertThat(runStatuses(id)).hasSize(8);

        act(id, "answer", new AnswerRequest("Return 204"));
        var answered = claim(id);
        assertThat(answered.task().stage()).isEqualTo("test");
        assertThat(reworkRounds(id)).isZero();
        findDefects(answered, "defect 5");

        var coder = claim(id);
        assertThat(coder.task().stage()).isEqualTo("implement");
        assertThat(coder.task().instructions()).contains("defect 4", "Return 204");
        assertThat(coder.previous()).last().isEqualTo(new StageOutput("test", "tester", "defect 5", true));
        assertThat(reworkRounds(id)).isEqualTo(1);
        succeed(coder, "done at last");
        succeed(claim(id), "ok");
        awaitStatus(id, "DONE");
    }

    @Test
    void holdsTheReworkBackWhileTheWorkItemIsPaused() {
        var id = submit("Pause during the check");
        succeed(claim(id), "first attempt");
        var test = claim(id);
        act(id, "pause");

        findDefects(test, "defect");

        awaitDueStage(id);
        assertThat(runs.claim()).isEmpty();
        awaitStatus(id, "PAUSED");
        act(id, "resume");
        var rework = claim(id);
        assertThat(rework.task().stage()).isEqualTo("implement");
        assertThat(rework.previous()).last().isEqualTo(new StageOutput("test", "tester", "defect", true));
        assertThat(reworkRounds(id)).isEqualTo(1);
        succeed(rework, "second attempt");
        succeed(claim(id), "ok");
        awaitStatus(id, "DONE");
    }

    @Test
    void storesAModelCallOnceAlsoAfterItsRunEnded() {
        var id = submit("Meter the calls");
        var run = claim(id);
        var call = call(run, attempt("claude-opus-5-5", 100, "0.5"));

        assertThat(ledger.record(call)).isTrue();
        assertThat(ledger.record(call)).isTrue();
        runs.finish(run.runId(), run.attempt(), new RunResult.Failed("stop here"));
        awaitStatus(id, "BLOCKED");
        assertThat(ledger.record(call)).isTrue();
        var late = call(run, attempt("claude-opus-5-5", 1, "0.1"));
        assertThat(ledger.record(late)).isTrue();

        for (var recorded : List.of(call, late)) {
            assertThat(jdbc.sql("select count(*) from agent_execution.model_call where id = ?")
                            .param(recorded.callId())
                            .query(Long.class)
                            .single())
                    .isEqualTo(1);
            assertThat(jdbc.sql("select count(*) from platform.outbox "
                                    + "where type = 'ModelUsageRecorded' and payload ->> 'callId' = ?")
                            .param(recorded.callId().toString())
                            .query(Long.class)
                            .single())
                    .isEqualTo(1);
        }
    }

    @Test
    void refusesTheUsageOfAnUnknownRun() {
        var call = new ModelCallUsage(
                UUID.randomUUID(),
                new RunId(UUID.randomUUID()),
                Instant.now(),
                List.of(attempt("claude-opus-5-5", 1, "0.1")));

        assertThat(ledger.record(call)).isFalse();
    }

    @Test
    void reportsUsageAndCostPerWorkItemAndRun() {
        var id = submit("Report the cost");
        var first = claim(id);
        ledger.record(call(first, attempt("claude-opus-5-5", 100, "0.25")));
        // A declined attempt and the model that took over, in one call.
        ledger.record(call(first, attempt("claude-opus-5-5", 10, "0.0001"), attempt("claude-opus-5", 20, "0.002")));
        runs.finish(first.runId(), first.attempt(), new RunResult.Succeeded("", ""));
        var second = claim(id);

        var before = usage(id);
        assertThat(before.runs()).hasSize(2);
        assertThat(before.runs().getLast().calls()).isZero();
        assertThat(before.runs().getLast().costUsd()).isEqualByComparingTo("0");
        assertThat(before.runs().getLast().costComplete()).isTrue();
        assertThat(before.runs().getLast().models()).isEmpty();

        ledger.record(call(second, attempt("claude-opus-5-5", 1, "0.5")));
        awaitLeaseExpiry();
        var retried = claim(id);
        assertThat(retried.attempt()).isEqualTo(2);
        ledger.record(call(retried, attempt("some-fallback-model", 2, null)));

        var report = usage(id);

        var implement = report.runs().getFirst();
        assertThat(implement.runId()).isEqualTo(first.runId().value());
        assertThat(implement.stage()).isEqualTo("implement");
        assertThat(implement.agentRole()).isEqualTo("coder");
        assertThat(implement.status()).isEqualTo("SUCCEEDED");
        assertThat(implement.attempts()).isEqualTo(1);
        assertThat(implement.calls()).isEqualTo(2);
        assertThat(implement.inputTokens()).isEqualTo(130);
        assertThat(implement.cacheWriteTokens()).isEqualTo(130 * 5);
        assertThat(implement.cacheReadTokens()).isEqualTo(130 * 4);
        assertThat(implement.outputTokens()).isEqualTo(130 * 5);
        assertThat(implement.costUsd()).isEqualByComparingTo("0.2521");
        assertThat(implement.costComplete()).isTrue();
        assertThat(implement.models()).containsExactlyInAnyOrder("claude-opus-5-5", "claude-opus-5");

        var test = report.runs().getLast();
        assertThat(test.attempts()).isEqualTo(2);
        assertThat(test.status()).isEqualTo("RUNNING");
        assertThat(test.calls()).isEqualTo(2);
        assertThat(test.inputTokens()).isEqualTo(3);
        assertThat(test.costUsd()).isEqualByComparingTo("0.5");
        assertThat(test.costComplete()).isFalse();

        var total = report.total();
        assertThat(total.calls()).isEqualTo(4);
        assertThat(total.inputTokens()).isEqualTo(133);
        assertThat(total.cacheWriteTokens()).isEqualTo(133 * 5);
        assertThat(total.cacheReadTokens()).isEqualTo(133 * 4);
        assertThat(total.outputTokens()).isEqualTo(133 * 5);
        assertThat(total.costUsd()).isEqualByComparingTo("0.7521");
        assertThat(total.costComplete()).isFalse();
        assertThat(total.models())
                .containsExactlyInAnyOrder("claude-opus-5-5", "claude-opus-5", "some-fallback-model");

        runs.finish(retried.runId(), retried.attempt(), new RunResult.Succeeded("", ""));
        awaitStatus(id, "DONE");
    }

    /** The example in the README is this answer, apart from the IDs of the runs. */
    @Test
    void answersWithTheUsageThatTheReadmeShows() {
        var id = submit("Show the usage");
        var coder = claim(id);
        ledger.record(call(
                coder,
                new ModelCallUsage.Attempt(
                        "claude-opus-5-5", 1200, 18000, 0, 42000, 3100, new BigDecimal("0.165200"))));
        runs.finish(coder.runId(), coder.attempt(), new RunResult.Succeeded("", ""));
        var tester = claim(id);
        ledger.record(call(
                tester,
                new ModelCallUsage.Attempt(
                        "claude-opus-5-5", 900, 9000, 0, 12000, 800, new BigDecimal("0.067000"))));

        var answer = http.get().uri("/work-items/{id}/usage", id).retrieve().body(String.class);

        var json = JsonMapper.shared();
        var example = """
                {
                  "total": {
                    "calls": 2,
                    "inputTokens": 2100,
                    "cacheWriteTokens": 27000,
                    "cacheReadTokens": 54000,
                    "outputTokens": 3900,
                    "costUsd": 0.2322,
                    "costComplete": true,
                    "models": ["claude-opus-5-5"]
                  },
                  "runs": [
                    {
                      "runId": "5f0c6a7e-2b1d-4c53-9a0e-3d2f8b6c1a90",
                      "stage": "implement",
                      "agentRole": "coder",
                      "status": "SUCCEEDED",
                      "attempts": 1,
                      "calls": 1,
                      "inputTokens": 1200,
                      "cacheWriteTokens": 18000,
                      "cacheReadTokens": 42000,
                      "outputTokens": 3100,
                      "costUsd": 0.1652,
                      "costComplete": true,
                      "models": ["claude-opus-5-5"]
                    },
                    {
                      "runId": "c7a4d1e2-8f63-4b0a-b5d9-1e6a2c4f7b38",
                      "stage": "test",
                      "agentRole": "tester",
                      "status": "RUNNING",
                      "attempts": 1,
                      "calls": 1,
                      "inputTokens": 900,
                      "cacheWriteTokens": 9000,
                      "cacheReadTokens": 12000,
                      "outputTokens": 800,
                      "costUsd": 0.067,
                      "costComplete": true,
                      "models": ["claude-opus-5-5"]
                    }
                  ]
                }
                """
                .replace("5f0c6a7e-2b1d-4c53-9a0e-3d2f8b6c1a90", coder.runId().toString())
                .replace("c7a4d1e2-8f63-4b0a-b5d9-1e6a2c4f7b38", tester.runId().toString());
        assertThat(json.readTree(answer)).isEqualTo(json.readTree(example));
        runs.finish(tester.runId(), tester.attempt(), new RunResult.Succeeded("", ""));
        awaitStatus(id, "DONE");
    }

    @Test
    void reportsNothingForAnUnknownWorkItem() {
        var report = usage(UUID.randomUUID());

        assertThat(report.runs()).isEmpty();
        assertThat(report.total().calls()).isZero();
        assertThat(report.total().costUsd()).isEqualByComparingTo("0");
        assertThat(report.total().costComplete()).isTrue();
    }

    @Test
    void addsUpTheCostOfARunAndItsWorkItem() {
        var id = submit("Add up the cost");
        var first = claim(id);
        assertThat(costs.ofRun(first.runId()).orElseThrow())
                .satisfies(cost -> {
                    assertThat(cost.workItemId().value()).isEqualTo(id);
                    assertThat(cost.run().costUsd()).isEqualByComparingTo("0");
                    assertThat(cost.run().complete()).isTrue();
                    assertThat(cost.workItem().costUsd()).isEqualByComparingTo("0");
                });
        ledger.record(call(first, attempt("claude-opus-5-5", 1, "0.25")));
        awaitLeaseExpiry();
        var retried = claim(id);
        ledger.record(call(retried, attempt("claude-opus-5-5", 1, "0.5")));
        runs.finish(retried.runId(), retried.attempt(), new RunResult.Succeeded("", ""));
        var second = claim(id);
        ledger.record(call(second, attempt("claude-opus-5-5", 1, "0.001"), attempt("some-fallback-model", 1, null)));

        var implement = costs.ofRun(first.runId()).orElseThrow();
        var test = costs.ofRun(second.runId()).orElseThrow();

        assertThat(implement.run().costUsd()).isEqualByComparingTo("0.75");
        assertThat(implement.run().complete()).isTrue();
        assertThat(test.run().costUsd()).isEqualByComparingTo("0.001");
        assertThat(test.run().complete()).isFalse();
        assertThat(test.workItem().costUsd()).isEqualByComparingTo("0.751");
        assertThat(test.workItem().complete()).isFalse();
        assertThat(costs.ofWorkItem(new WorkItemId(id))).isEqualTo(test.workItem());
        assertThat(costs.ofRun(new RunId(UUID.randomUUID()))).isEmpty();
        runs.finish(second.runId(), second.attempt(), new RunResult.Succeeded("", ""));
        awaitStatus(id, "DONE");
    }

    @Test
    void reportsThatABudgetIsUsedUpOncePerRun() throws Exception {
        var id = submit("Spend the budget");
        var run = claim(id);
        assertThat(guard.check(run.runId()).orElseThrow()).satisfies(check -> {
            assertThat(check.runBudgetUsd()).isEqualByComparingTo("6");
            assertThat(check.workItemBudgetUsd()).isEqualByComparingTo("40");
            assertThat(check.runCostUsd()).isEqualByComparingTo("0");
        });
        assertThat(budgetsExceeded(run.runId())).isZero();
        ledger.record(call(run, attempt("claude-opus-5-5", 1, "6")));

        var start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var checks = IntStream.range(0, 2)
                    .mapToObj(_ -> CompletableFuture.supplyAsync(
                            () -> {
                                awaitUninterruptibly(start);
                                return guard.check(run.runId()).orElseThrow();
                            },
                            executor))
                    .toList();
            start.countDown();
            for (var check : checks) {
                assertThat(check.get().runCostUsd()).isEqualByComparingTo("6");
            }
        }

        assertThat(budgetsExceeded(run.runId())).isEqualTo(1);
        assertThat(jdbc.sql("""
                        select payload ->> 'scope' from platform.outbox
                        where type = 'BudgetExceeded' and payload -> 'runId' ->> 'value' = ?""")
                        .param(run.runId().value().toString())
                        .query(String.class)
                        .single())
                .isEqualTo("RUN");

        assertThat(setBudget(id, "{\"workItemBudgetUsd\": 50, \"runBudgetUsd\": 8}").status()).isEqualTo(200);
        assertThat(guard.check(run.runId()).orElseThrow()).satisfies(check -> {
            assertThat(check.runBudgetUsd()).isEqualByComparingTo("8");
            assertThat(check.workItemBudgetUsd()).isEqualByComparingTo("50");
        });
        runs.finish(run.runId(), run.attempt(), new RunResult.Failed("stop here"));
        awaitStatus(id, "BLOCKED");
    }

    /** The example in the README is this answer. */
    @Test
    void showsTheBudgetAsTheReadmeDoes() {
        var id = submit("Show the budget");
        var run = claim(id);
        guard.check(run.runId());
        ledger.record(call(run, attempt("claude-opus-5-5", 1, "0.2322")));

        var answer = http.get().uri("/work-items/{id}/budget", id).retrieve().body(String.class);

        var json = JsonMapper.shared();
        assertThat(json.readTree(answer)).isEqualTo(json.readTree("""
                {
                  "workItemBudgetUsd": 40,
                  "runBudgetUsd": 6,
                  "costUsd": 0.2322,
                  "costComplete": true,
                  "leftUsd": 39.7678
                }
                """));
        runs.finish(run.runId(), run.attempt(), new RunResult.Failed("stop here"));
        awaitStatus(id, "BLOCKED");
    }

    @Test
    void refusesWrongBudgetRequests() {
        var id = submit("Refuse wrong budgets");
        var run = claim(id);
        var unknown = UUID.randomUUID();

        for (var body : List.of(
                "{}",
                "{\"workItemBudgetUsd\": 40}",
                "{\"workItemBudgetUsd\": 40, \"runBudgetUsd\": 0}",
                "{\"workItemBudgetUsd\": -1, \"runBudgetUsd\": 6}")) {
            assertThat(setBudget(id, body).status()).as(body).isEqualTo(400);
        }
        assertThat(setBudget(unknown, "{\"workItemBudgetUsd\": 40, \"runBudgetUsd\": 6}").status())
                .isEqualTo(404);
        assertThat(reply(http.get().uri("/work-items/{id}/budget", unknown)).status()).isEqualTo(404);
        assertThat(guard.check(new RunId(unknown))).isEmpty();
        assertThat(jdbc.sql("select count(*) from governance.budget where work_item_id in (?, ?)")
                        .params(id, unknown)
                        .query(Long.class)
                        .single())
                .isZero();
        runs.finish(run.runId(), run.attempt(), new RunResult.Failed("stop here"));
        awaitStatus(id, "BLOCKED");
    }

    private Reply setBudget(UUID id, String body) {
        return reply(http.put()
                .uri("/work-items/{id}/budget", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body));
    }

    private long budgetsExceeded(RunId runId) {
        return jdbc.sql("""
                        select count(*) from platform.outbox
                        where type = 'BudgetExceeded' and payload -> 'runId' ->> 'value' = ?""")
                .param(runId.value().toString())
                .query(Long.class)
                .single();
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private UsageController.UsageResponse usage(UUID workItemId) {
        return http.get()
                .uri("/work-items/{id}/usage", workItemId)
                .retrieve()
                .body(UsageController.UsageResponse.class);
    }

    private static ModelCallUsage call(ClaimedRun run, ModelCallUsage.Attempt... attempts) {
        return new ModelCallUsage(UUID.randomUUID(), run.runId(), Instant.now(), List.of(attempts));
    }

    /** {@code tokens} of input, and multiples of it for the other counts, so that sums tell them apart. */
    private static ModelCallUsage.Attempt attempt(String model, long tokens, String costUsd) {
        return new ModelCallUsage.Attempt(
                model,
                tokens,
                2 * tokens,
                3 * tokens,
                4 * tokens,
                5 * tokens,
                costUsd == null ? null : new BigDecimal(costUsd));
    }

    private static void awaitLeaseExpiry() {
        await().pollDelay(LEASE).atMost(LEASE.plusSeconds(5)).until(() -> true);
    }

    private void succeed(ClaimedRun run, String output) {
        runs.finish(run.runId(), run.attempt(), new RunResult.Succeeded("", output));
    }

    private void findDefects(ClaimedRun run, String findings) {
        runs.finish(run.runId(), run.attempt(), new RunResult.DefectsFound("It is wrong", findings));
    }

    private void redeliverDefects(UUID workItemId, RunId runId, String findings) {
        var eventId = jdbc.sql("""
                        select event_id from platform.outbox
                        where type = 'DefectsFound' and payload -> 'runId' ->> 'value' = ?""")
                .param(runId.value().toString())
                .query(UUID.class)
                .single();

        starter.on(eventId, new DefectsFound(runId, new WorkItemId(workItemId), "test", findings));
    }

    private int reworkRounds(UUID workItemId) {
        return jdbc.sql("select rework_rounds from work_management.work_item where id = ?")
                .param(workItemId)
                .query(Integer.class)
                .single();
    }

    @Test
    void givesARunToAnotherWorkerWhenTheLeaseExpires() throws Exception {
        var id = submit("Survive a dead worker");
        var dead = claim(id);
        Thread.sleep(LEASE);

        var next = claim(id);

        assertThat(next.runId()).isEqualTo(dead.runId());
        assertThat(next.attempt()).isEqualTo(2);
        assertThat(runs.renew(dead.runId(), dead.attempt())).isFalse();
        assertThat(runs.renew(next.runId(), next.attempt())).isTrue();
        runs.finish(dead.runId(), dead.attempt(), new RunResult.Succeeded("Too late", "stale"));
        runs.finish(next.runId(), next.attempt(), new RunResult.Succeeded("In time", "fresh"));
        var test = claim(id);
        assertThat(test.previous()).extracting(StageOutput::output).containsExactly("fresh");
        runs.finish(test.runId(), test.attempt(), new RunResult.Succeeded("", ""));
    }

    @Test
    void blocksTheWorkItemWhenEveryAttemptDies() throws Exception {
        var id = submit("Kills its workers");
        for (int attempt = 1; attempt <= 2; attempt++) {
            assertThat(claim(id).attempt()).isEqualTo(attempt);
            Thread.sleep(LEASE);
        }

        assertThat(runs.claim()).isEmpty();

        assertThat(awaitStatus(id, "BLOCKED").blockedReason()).contains("stopped responding on all 2 attempts");
    }

    @Test
    void ignoresARedeliveredEvent() {
        var id = submit("Deliver once");
        var run = claim(id);
        runs.finish(run.runId(), run.attempt(), new RunResult.Failed("stop here"));
        awaitStatus(id, "BLOCKED");
        var eventId = jdbc.sql("""
                        select event_id from platform.outbox
                        where type = 'IntentReceived' and payload -> 'workItemId' ->> 'value' = ?""")
                .param(id.toString())
                .query(UUID.class)
                .single();

        starter.on(eventId, new IntentReceived(new WorkItemId(id)));

        assertThat(runs.claim()).isEmpty();
        assertThat(awaitStatus(id, "BLOCKED").blockedReason()).contains("stop here");
    }

    @Test
    void retriesTheBlockedStageWithTheResultsOfTheEarlierOnes() {
        var id = submit("Survive an outage");
        var implement = claim(id);
        runs.finish(implement.runId(), implement.attempt(), new RunResult.Succeeded("Wrote it", "class Health {}"));
        var failed = claim(id);
        runs.finish(failed.runId(), failed.attempt(), new RunResult.Failed("outage"));
        awaitStatus(id, "BLOCKED");

        var retried = act(id, "retry");

        assertThat(retried.status()).isEqualTo(200);
        assertThat(retried.body()).contains("\"status\":\"IN_PROGRESS\"");
        var second = act(id, "retry");
        assertThat(second.status()).isEqualTo(409);
        assertThat(second.body()).contains("IN_PROGRESS");
        var test = claim(id);
        assertThat(test.runId()).isNotEqualTo(failed.runId());
        assertThat(test.task().stage()).isEqualTo("test");
        assertThat(test.previous()).containsExactly(new StageOutput("implement", "coder", "class Health {}", false));

        workItems.block(new WorkItemId(id), failed.runId(), "Stage 'test' failed: outage, delivered again");

        assertThat(awaitStatus(id, "IN_PROGRESS").blockedReason()).isNull();
        runs.finish(test.runId(), test.attempt(), new RunResult.Succeeded("", ""));
        awaitStatus(id, "DONE");
    }

    @Test
    void givesTheAnswerToEveryLaterRun() {
        var id = submit("Add an endpoint");
        var first = claim(id);
        runs.finish(first.runId(), first.attempt(), new RunResult.Failed("Which service?"));
        awaitStatus(id, "BLOCKED");

        assertThat(act(id, "answer", new AnswerRequest(" ")).status()).isEqualTo(400);
        awaitStatus(id, "BLOCKED");
        assertThat(act(id, "answer", new AnswerRequest("The payment service")).status()).isEqualTo(200);

        var answered = claim(id);
        assertThat(answered.task().stage()).isEqualTo("implement");
        assertThat(answered.task().instructions())
                .startsWith("Add an endpoint")
                .contains("Which service?", "The payment service");
        runs.finish(answered.runId(), answered.attempt(), new RunResult.Failed("flaky build"));
        awaitStatus(id, "BLOCKED");
        act(id, "retry");

        var retried = claim(id);
        assertThat(retried.task().instructions()).isEqualTo(answered.task().instructions());
        runs.finish(retried.runId(), retried.attempt(), new RunResult.Succeeded("", ""));
        var test = claim(id);
        assertThat(test.task().instructions()).isEqualTo(answered.task().instructions());
        runs.finish(test.runId(), test.attempt(), new RunResult.Succeeded("", ""));
        awaitStatus(id, "DONE");
    }

    @Test
    void cancellingStopsTheRunningAgent() {
        var id = submit("Cancel while working");
        var run = claim(id);

        assertThat(act(id, "cancel").status()).isEqualTo(200);

        awaitRuns(id, "CANCELLED");
        assertThat(access.find(run.token())).isEmpty();
        assertThat(runs.renew(run.runId(), run.attempt())).isFalse();
        runs.finish(run.runId(), run.attempt(), new RunResult.Succeeded("Too late", "stale"));
        awaitRuns(id, "CANCELLED");
        awaitStatus(id, "CANCELLED");
        assertThat(act(id, "cancel").status()).isEqualTo(200);
        assertThat(act(id, "retry").status()).isEqualTo(409);
        assertThat(runs.claim()).isEmpty();
    }

    @Test
    void cancellingWithdrawsAWaitingRun() {
        var id = submit("Cancel before work");
        awaitRuns(id, "QUEUED");

        act(id, "cancel");

        awaitRuns(id, "CANCELLED");
        assertThat(runs.claim()).isEmpty();
        awaitStatus(id, "CANCELLED");
    }

    @Test
    void aWorkItemCancelledBetweenTwoStagesStartsNoFurtherRun() {
        var id = submit("Cancel between stages");
        var implement = claim(id);
        // Holds the next stage back, so that the cancel certainly comes in between.
        act(id, "pause");
        runs.finish(implement.runId(), implement.attempt(), new RunResult.Succeeded("", ""));
        awaitDueStage(id);

        act(id, "cancel");

        assertThat(workItems.enterStage(
                        new WorkItemId(id), "test", new RunId(UUID.randomUUID()), implement.runId()))
                .isFalse();
        awaitStatus(id, "CANCELLED");
        awaitRuns(id, "SUCCEEDED");
        assertThat(runs.claim()).isEmpty();
    }

    @Test
    void aPausedWorkItemStartsNoFurtherStageUntilResumed() {
        var id = submit("Pause while working");
        var implement = claim(id);
        assertThat(act(id, "pause").status()).isEqualTo(200);
        assertThat(act(id, "pause").status()).isEqualTo(409);
        runs.finish(implement.runId(), implement.attempt(), new RunResult.Succeeded("", "class Health {}"));
        awaitDueStage(id);
        assertThat(runs.claim()).isEmpty();
        awaitStatus(id, "PAUSED");

        assertThat(act(id, "resume").status()).isEqualTo(200);

        var test = claim(id);
        assertThat(test.task().stage()).isEqualTo("test");
        assertThat(test.previous()).containsExactly(new StageOutput("implement", "coder", "class Health {}", false));
        runs.finish(test.runId(), test.attempt(), new RunResult.Succeeded("", ""));
        awaitStatus(id, "DONE");
        var cancelled = act(id, "cancel");
        assertThat(cancelled.status()).isEqualTo(409);
        assertThat(cancelled.body()).contains("DONE");
        assertThat(act(id, "resume").status()).isEqualTo(409);
    }

    @Test
    void resumingBeforeTheRunEndsStartsNoSecondRun() {
        var id = submit("Pause briefly");
        var implement = claim(id);
        act(id, "pause");

        act(id, "resume");

        assertThat(runs.claim()).isEmpty();
        runs.finish(implement.runId(), implement.attempt(), new RunResult.Succeeded("", ""));
        var test = claim(id);
        runs.finish(test.runId(), test.attempt(), new RunResult.Succeeded("", ""));
        awaitStatus(id, "DONE");
        assertThat(runStatuses(id)).hasSize(2);
    }

    @Test
    void refusesActionsOnAnUnknownWorkItem() {
        var id = UUID.randomUUID();

        for (var action : List.of("retry", "cancel", "pause", "resume")) {
            assertThat(act(id, action).status()).isEqualTo(404);
        }
        assertThat(act(id, "answer", new AnswerRequest("yes")).status()).isEqualTo(404);
    }

    private Reply act(UUID id, String action) {
        return reply(http.post().uri("/work-items/{id}/{action}", id, action));
    }

    private Reply act(UUID id, String action, Object body) {
        return reply(http.post().uri("/work-items/{id}/{action}", id, action).body(body));
    }

    private static Reply reply(RestClient.RequestHeadersSpec<?> request) {
        return request.exchange((_, response) -> new Reply(
                response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private List<String> runStatuses(UUID workItemId) {
        return jdbc.sql("select status from agent_execution.run where work_item_id = ?")
                .param(workItemId)
                .query(String.class)
                .list();
    }

    /** Waits until the work item has runs and all of them have this status. */
    private void awaitRuns(UUID workItemId, String status) {
        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(() -> assertThat(runStatuses(workItemId)).containsOnly(status));
    }

    /** Waits until the orchestrator has handed a stage to a paused work item. */
    private void awaitDueStage(UUID workItemId) {
        await().atMost(Duration.ofSeconds(20))
                .until(() -> jdbc.sql("""
                                select count(*) from work_management.work_item
                                where id = ? and due_stage is not null""")
                        .param(workItemId)
                        .query(Long.class)
                        .single() == 1);
    }

    private ClaimedRun claim(UUID workItemId) {
        var run = await().atMost(Duration.ofSeconds(20)).until(runs::claim, Optional::isPresent).orElseThrow();
        assertThat(run.task().workItemId().value()).isEqualTo(workItemId);
        return run;
    }

    private UUID submit(String text) {
        return http.post()
                .uri("/intents")
                .body(new IntentRequest("demo", text))
                .retrieve()
                .body(WorkItemResponse.class)
                .id();
    }

    private WorkItemResponse awaitStatus(UUID id, String status) {
        return await().atMost(Duration.ofSeconds(20))
                .until(
                        () -> http.get().uri("/work-items/{id}", id).retrieve().body(WorkItemResponse.class),
                        w -> w.status().equals(status));
    }
}
