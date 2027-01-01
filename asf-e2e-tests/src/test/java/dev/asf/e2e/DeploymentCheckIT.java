package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * A deployment that a pipeline reports is checked against the telemetry. The server is a fake that answers an error
 * rate that is low before the deployment and high after it.
 */
class DeploymentCheckIT {

    private static final Pattern START = Pattern.compile("(^|&)start=(\\d+)");

    private static FakeClaude claude;
    private static Factory factory;
    private static HttpServer telemetry;
    private static Instant deployed;

    @TempDir
    static Path directory;

    @BeforeAll
    static void startFactory() throws Exception {
        deployed = Instant.now().minus(Duration.ofMinutes(5));
        telemetry = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        telemetry.createContext("/api/v1/query_range", DeploymentCheckIT::answer);
        telemetry.start();
        claude = new FakeClaude();
        factory = new Factory(claude.url(), directory, Factory::writeReadme, "test-key",
                Map.of(Factory.Service.CONTROL_PLANE, Map.of(
                        "ASF_TELEMETRY_URL", "http://127.0.0.1:" + telemetry.getAddress().getPort(),
                        "ASF_TELEMETRY_SWEEP_INTERVAL", "1s")));
        factory.start();
        var configured = Files.writeString(
                directory.resolve("with-telemetry.yaml"),
                Files.readString(directory.resolve("repositories.yaml")) + """

                        asf.sandbox.repositories.pr.releases.production: production
                        asf.sandbox.repositories.pr.telemetry:
                          window: 2m
                          settle: 0s
                          signals:
                            - name: error-rate
                              query: errors
                              worse: higher
                              by: 50%
                        """);
        factory.restart(Factory.Service.CONTROL_PLANE, Map.of("ASF_REPOSITORIES_FILE", configured.toString()));
        factory.github().commit("acme/pr", "main", "src/main/Note.java", "class Note {}\n", "maintainer");
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        claude.close();
        telemetry.stop(0);
    }

    private static void answer(com.sun.net.httpserver.HttpExchange exchange) throws IOException {
        var form = URLDecoder.decode(
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        var start = START.matcher(form);
        var from = start.find() ? Long.parseLong(start.group(2)) : 0;
        var value = from < deployed.getEpochSecond() ? "0.01" : "0.20";
        var body = ("{\"status\":\"success\",\"data\":{\"resultType\":\"matrix\",\"result\":[{\"metric\":{},"
                        + "\"values\":[[%d,\"%s\"],[%d,\"%s\"]]}]}}")
                .formatted(from, value, from + 60, value)
                .getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    @Test
    void aReportedDeploymentThatMakesThingsWorseIsFoundAndJournaled() throws Exception {
        var http = factory.api();
        var commit = factory.github().branch("acme/pr", "main");

        http.post()
                .uri("/deployments")
                .body(Map.of("repository", "pr", "commit", commit, "deployedAt", deployed.toString()))
                .retrieve()
                .toBodilessEntity();

        var checks = await().atMost(Duration.ofSeconds(60)).until(
                () -> http.get()
                        .uri("/deployment-checks?repository=pr")
                        .retrieve()
                        .body(JsonNode.class)
                        .path("checks"),
                found -> found.size() == 1 && !found.get(0).path("state").asString().equals("PENDING"));

        var check = checks.get(0);
        assertThat(check.path("state").asString()).isEqualTo("REGRESSED");
        assertThat(check.path("commit").asString()).isEqualTo(commit);
        var signal = check.path("signals").get(0);
        assertThat(signal.path("before").asDouble()).isEqualTo(0.01);
        assertThat(signal.path("after").asDouble()).isEqualTo(0.20);
    }
}
