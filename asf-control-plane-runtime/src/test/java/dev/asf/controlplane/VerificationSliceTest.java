package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpServer;
import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentexecution.api.RunQueue;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.agentexecution.client.HttpRunQueue;
import dev.asf.platform.security.ServiceName;
import dev.asf.workmanagement.rest.WorkItemController.IntentRequest;
import dev.asf.workmanagement.rest.WorkItemController.WorkItemResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** A workflow whose review has exit criteria: the system decides about findings, not the verdict of the agent. */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "asf.outbox.poll-interval=50ms",
            "asf.verification.sweep-interval=50ms",
            "asf.agents-dir=../config/agents",
            "asf.policies-dir=../config/policies",
            "asf.quality-file=../config/quality.yaml"
        })
class VerificationSliceTest {

    private static final String WORKFLOW = """
            workflow: simple
            version: 1.2.0
            stages:
              - id: implement
                agent: coder
              - id: review
                agent: reviewer
                rework: { stage: implement, max-rounds: 3 }
                exit: { fail-on: high }
            """;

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
    private static String token;

    private static synchronized Identities identities() {
        if (identities == null) {
            identities = Identities.in(directory);
            token = identities.addUser("requester", "operator");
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
        Files.writeString(workflows.resolve("simple-1.2.0.yaml"), WORKFLOW);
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

    private RestClient http;
    private RunQueue runs;

    @BeforeEach
    void client() {
        var url = "http://localhost:" + port;
        identities();
        http = RestClient.builder()
                .baseUrl(url)
                .defaultHeaders(headers -> headers.setBearerAuth(token))
                .build();
        runs = new HttpRunQueue(RestClient.builder()
                .baseUrl(url)
                .requestInterceptor(identities().as(ServiceName.AGENT_WORKER, ServiceName.CONTROL_PLANE))
                .build());
    }

    @Test
    void aSevereFindingOfAReviewerThatSaysDoneReturnsTheWorkToTheCoder() {
        var id = http.post()
                .uri("/intents")
                .body(new IntentRequest("demo", "Add a health endpoint"))
                .retrieve()
                .body(WorkItemResponse.class)
                .id();

        succeed(claim(id), "Wrote it", null);
        succeed(claim(id), "Reviewed", report("high"));

        var again = claim(id);
        assertThat(again.task().agentRole()).isEqualTo("coder");
        assertThat(again.previous()).anySatisfy(previous -> {
            assertThat(previous.agentRole()).isEqualTo("factory-checks");
            assertThat(previous.stage()).isEqualTo("review");
            assertThat(previous.defectsFound()).isTrue();
            assertThat(previous.output()).contains("SQL from input");
        });

        succeed(again, "Corrected", null);
        succeed(claim(id), "Reviewed", report("low"));

        awaitStatus(id, "DONE");
        assertThat(jdbc.sql("select status from quality.verification order by requested_at")
                        .query(String.class)
                        .list())
                .containsExactly("FAILED", "PASSED");
    }

    private static String report(String severity) {
        return "{\"output\":\"Reviewed\",\"defectsFound\":false,\"findings\":[{\"severity\":\"" + severity
                + "\",\"category\":\"security\",\"path\":\"A.java\",\"line\":1,\"problem\":\"SQL from input\","
                + "\"consequence\":\"data is read\"}]}";
    }

    private void succeed(ClaimedRun run, String output, String report) {
        runs.finish(run.runId(), run.attempt(), new RunResult.Succeeded("", output, null, report));
    }

    private ClaimedRun claim(UUID workItemId) {
        var run = await().atMost(Duration.ofSeconds(20)).until(runs::claim, Optional::isPresent).orElseThrow();
        assertThat(run.task().workItemId().value()).isEqualTo(workItemId);
        return run;
    }

    private void awaitStatus(UUID id, String status) {
        await().atMost(Duration.ofSeconds(20))
                .until(
                        () -> http.get().uri("/work-items/{id}", id).retrieve().body(WorkItemResponse.class),
                        w -> w.status().equals(status));
    }
}
