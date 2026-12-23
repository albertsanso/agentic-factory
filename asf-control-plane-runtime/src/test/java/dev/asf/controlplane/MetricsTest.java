package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpServer;
import dev.asf.agentexecution.core.RunClaim;
import dev.asf.agentexecution.core.application.claimrun.ClaimRunCommand;
import dev.asf.agentexecution.core.application.finishrun.FinishRunCommand;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.platform.security.ServiceName;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import org.albertsanso.commons.command.CommandBus;
import org.junit.jupiter.api.AfterAll;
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
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/** The metrics of work that goes through the control plane, with the test in the role of the agent worker. */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "asf.outbox.poll-interval=50ms",
            "asf.policies-dir=../config/policies",
            "asf.quality-file=../config/quality.yaml"
        })
@DirtiesContext
class MetricsTest {

    @TestConfiguration
    static class Database {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17-alpine");
        }
    }

    /** Stands in for the execution process: it names the one repository. */
    private static final HttpServer EXECUTION = execution();

    @TempDir
    static Path directory;

    private static Identities identities;
    private static String token;

    private static synchronized Identities identities() {
        if (identities == null) {
            identities = Identities.in(directory);
            token = identities.addUser("ann", "requester");
        }
        return identities;
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add("asf.service-key-file", () -> identities().keyFile(ServiceName.CONTROL_PLANE).toString());
        registry.add("asf.service-public-keys-dir", () -> identities().publicKeys().toString());
        registry.add("asf.users-file", () -> identities().users().toString());
        registry.add("asf.execution-url", () -> "http://127.0.0.1:" + EXECUTION.getAddress().getPort());
        // Whose Tester reports as text, which is what this test sends.
        registry.add("asf.agents-dir", () -> TwoStageWorkflows.agentsIn(directory));
        // Without a gate, the work item is done when its last stage is.
        registry.add("asf.workflows-dir", () -> {
            try {
                var workflows = Files.createDirectories(directory.resolve("workflows"));
                var file = workflows.resolve("simple-1.0.0.yaml");
                if (!Files.exists(file)) {
                    Files.copy(Path.of("../config/workflows/simple-1.0.0.yaml"), file);
                }
                return workflows.toString();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private static HttpServer execution() {
        try {
            var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                var body = "[\"demo\"]".getBytes();
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @AfterAll
    static void stopExecution() {
        EXECUTION.stop(0);
    }

    @LocalServerPort
    int port;

    @Autowired
    CommandBus commands;

    @Autowired
    MeterRegistry meters;

    @Autowired
    JdbcClient jdbc;

    @Test
    void aWorkItemThatGoesToDoneIsCountedOnceAlsoWhenItsEventsAreDeliveredAgain() {
        var api = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .defaultHeaders(headers -> headers.setBearerAuth(token))
                .build();
        var location = api.post()
                .uri("/intents")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("repository", "demo", "text", "Do it"))
                .retrieve()
                .toBodilessEntity()
                .getHeaders()
                .getLocation();
        for (var stage : new String[] {"implement", "test"}) {
            var claim = await().atMost(Duration.ofSeconds(30))
                    .until(() -> commands.push(new ClaimRunCommand()), response -> response.isSuccess());
            var run = (RunClaim) claim.getResponse();
            assertThat(run.task().stage()).isEqualTo(stage);
            commands.push(new FinishRunCommand(run.runId(), 1, new RunOutcome.Succeeded("s", "o")));
        }
        await().atMost(Duration.ofSeconds(30)).until(() -> api.get()
                .uri(location.getPath())
                .retrieve()
                .body(JsonNode.class)
                .path("status")
                .asString()
                .equals("DONE"));

        counted();
        jdbc.sql("update platform.outbox set published_at = null").update();
        await().atMost(Duration.ofSeconds(30)).until(() -> jdbc.sql(
                        "select count(*) from platform.outbox where published_at is null")
                .query(Long.class)
                .single() == 0);
        counted();
    }

    private void counted() {
        assertThat(meters.get("asf.work_item.finished").tag("outcome", "done").counter().count())
                .isOne();
        assertThat(meters.get("asf.work_item.lead_time").timer().count()).isOne();
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(
                                meters.get("asf.work_item.cost").summary().count())
                        .isOne());
        assertThat(meters.get("asf.run.finished").tags("role", "coder", "status", "succeeded").counter().count())
                .isOne();
        assertThat(meters.get("asf.work_item.in_status").tag("status", "done").gauge().value())
                .isOne();
    }
}
