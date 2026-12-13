package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.agentexecution.api.RunQueue;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.agentexecution.api.StageOutput;
import dev.asf.agentexecution.client.HttpRunAccess;
import dev.asf.agentexecution.client.HttpRunQueue;
import dev.asf.orchestrator.dbos.WorkflowStarter;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.IntentReceived;
import dev.asf.workmanagement.rest.WorkItemController.IntentRequest;
import dev.asf.workmanagement.rest.WorkItemController.WorkItemResponse;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Drives the control plane over HTTP, with the test in the role of the agent worker. */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {"asf.outbox.poll-interval=50ms", "asf.run-lease=1s", "asf.run-max-attempts=2"})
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

    @DynamicPropertySource
    static void executionUrl(DynamicPropertyRegistry registry) {
        registry.add("asf.execution-url", () -> "http://localhost:" + EXECUTION.getAddress().getPort());
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    WorkflowStarter starter;

    private RestClient http;
    private RunQueue runs;
    private RunAccess access;

    @BeforeEach
    void client() {
        http = RestClient.create("http://localhost:" + port);
        runs = new HttpRunQueue(http);
        access = new HttpRunAccess(http);
    }

    @Test
    void rejectsAnIntentForAnUnknownRepository() {
        var before = workItems();

        var response = post("missing");

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body()).contains("repository: 'missing' is not configured");
        assertThat(workItems()).isEqualTo(before);
    }

    @Test
    void listsTheRepositories() {
        assertThat(http.get().uri("/repositories").retrieve().body(String[].class)).containsExactly("demo");
    }

    @Test
    void refusesIntentsWhileTheExecutionProcessCannotBeAsked() {
        var before = workItems();
        executionDown = true;
        try {
            assertThat(post("demo").status()).isEqualTo(503);
            Integer listing = http.get()
                    .uri("/repositories")
                    .exchange((_, response) -> response.getStatusCode().value());
            assertThat(listing).isEqualTo(503);
            assertThat(workItems()).isEqualTo(before);
        } finally {
            executionDown = false;
        }
    }

    record Reply(int status, String body) {}

    private Reply post(String repository) {
        return http.post()
                .uri("/intents")
                .body(new IntentRequest("requester", repository, "Do it"))
                .exchange((_, response) -> new Reply(
                        response.getStatusCode().value(),
                        new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private long workItems() {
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
        assertThat(test.previous()).containsExactly(new StageOutput("implement", "coder", "class Health {}"));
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

    private ClaimedRun claim(UUID workItemId) {
        var run = await().atMost(Duration.ofSeconds(20)).until(runs::claim, Optional::isPresent).orElseThrow();
        assertThat(run.task().workItemId().value()).isEqualTo(workItemId);
        return run;
    }

    private UUID submit(String text) {
        return http.post()
                .uri("/intents")
                .body(new IntentRequest("requester", "demo", text))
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
