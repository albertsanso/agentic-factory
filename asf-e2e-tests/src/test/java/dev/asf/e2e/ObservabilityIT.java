package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.sun.net.httpserver.HttpServer;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.observability.RunTrace;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What the five processes export about a work item whose first run loses its worker. */
class ObservabilityIT {

    private static final String PROMPT = "prompt-marker-7f3a";
    private static final String FILE_CONTENT = "file-content-marker-91bc";

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    /** The tokens of the claims, seen between the worker and the control plane. */
    private final List<String> runTokens = new CopyOnWriteArrayList<>();

    @TempDir
    Path directory;

    @Test
    void theRunsOfAWorkItemCanBeFollowedAcrossTheProcessesWithoutTheirContent() throws Exception {
        try (var claude = new FakeClaude();
                var collector = new OtlpReceiver()) {
            var target = new CompletableFuture<Factory>();
            var proxy = proxy(target);
            try (var factory = new Factory(
                            claude.url(),
                            directory,
                            repository -> {
                                Factory.writeReadme(repository);
                                Files.writeString(repository.resolve("README.md"), FILE_CONTENT + "\n");
                                commit(repository);
                            },
                            "test-key",
                            Map.of(Factory.Service.WORKER, Map.of(
                                    "ASF_CONTROL_PLANE_URL",
                                    "http://127.0.0.1:" + proxy.getAddress().getPort())))
                    .observed(collector.url())) {
                target.complete(factory);
                factory.start();
                var workItem = deliverAfterALostWorker(factory, claude);
                verifyTraces(factory, collector, workItem);
                verifyMetrics(collector);
                verifyContent(factory, collector);
                verifyHealth(factory);
            } finally {
                proxy.stop(0);
            }
        }
    }

    private String deliverAfterALostWorker(Factory factory, FakeClaude claude) throws Exception {
        var asked = new CompletableFuture<Void>();
        var answer = new CompletableFuture<Void>();
        var first = new AtomicBoolean(true);
        claude.gate = _ -> {
            if (first.getAndSet(false)) {
                asked.complete(null);
                return answer;
            }
            return CompletableFuture.completedFuture(null);
        };
        var location = factory.api()
                .post()
                .uri("/intents")
                .body(Map.of("repository", "demo", "text", "Greet people, " + PROMPT))
                .retrieve()
                .toBodilessEntity()
                .getHeaders()
                .getLocation();
        var id = location.getPath().substring(location.getPath().lastIndexOf('/') + 1);
        await().atMost(Duration.ofSeconds(60)).until(asked::isDone);
        // The worker dies while the model answers: its lease expires and the run is claimed again.
        factory.kill(Factory.Service.WORKER);
        answer.complete(null);
        factory.start(Factory.Service.WORKER);
        await().atMost(Duration.ofSeconds(120)).pollInterval(Duration.ofMillis(500)).until(() -> {
            var status = factory.api()
                    .get()
                    .uri("/work-items/{id}", id)
                    .retrieve()
                    .body(JsonNode.class)
                    .path("status")
                    .asString();
            if (status.equals("AWAITING_APPROVAL")) {
                factory.approve(id);
            }
            assertThat(status).isNotIn("BLOCKED", "CANCELLED");
            return status.equals("DONE");
        });
        return id;
    }

    private void verifyTraces(Factory factory, OtlpReceiver collector, String workItem) throws Exception {
        var runs = runs(factory);
        var roles = roles(factory);
        // The Coder, the Tester, the Reviewer and the Security agent.
        assertThat(runs).hasSize(4);
        assertThat(runs.values()).contains(2);
        var services = Set.of(
                "asf-control-plane",
                "asf-llm-gateway",
                "asf-tool-gateway",
                "asf-execution",
                "asf-agent-worker");
        // Processes send their spans in batches, so they take a moment.
        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> {
            var spans = collector.spans();
            runs.forEach((run, attempts) -> {
                var trace = RunTrace.traceId(new RunId(run));
                var ofRun = spans.stream()
                        .filter(span -> run.toString().equals(span.attributes().get("asf.run.id")))
                        .toList();
                assertThat(ofRun).extracting(OtlpReceiver.Span::traceId).containsOnly(trace);
                // The Reviewer and the Security agent call no tool, so their runs never reach the sandbox.
                var expected = roles.get(run).equals("coder") || roles.get(run).equals("tester")
                        ? services
                        : Set.of("asf-control-plane", "asf-llm-gateway", "asf-agent-worker");
                assertThat(ofRun).extracting(OtlpReceiver.Span::service).containsAll(expected);
                // Every span in the trace, also those of HTTP requests, names the work item.
                assertThat(spans)
                        .filteredOn(span -> span.traceId().equals(trace))
                        .allSatisfy(span -> assertThat(span.attributes())
                                .as(span.service() + " " + span.name())
                                .containsEntry("asf.work_item.id", workItem));
                assertThat(ofRun).filteredOn(span -> span.name().equals("run")).hasSize(1);
                assertThat(ofRun)
                        .filteredOn(span -> span.name().equals("attempt"))
                        .extracting(span -> span.attributes().get("asf.run.attempt"))
                        .containsExactlyInAnyOrderElementsOf(
                                java.util.stream.IntStream.rangeClosed(1, attempts)
                                        .mapToObj(Integer::toString)
                                        .toList());
            });
            // Searching for the work item finds every run of it.
            assertThat(spans.stream()
                            .filter(span -> workItem.equals(span.attributes().get("asf.work_item.id")))
                            .map(OtlpReceiver.Span::traceId)
                            .collect(Collectors.toSet()))
                    .containsAll(runs.keySet().stream()
                            .map(run -> RunTrace.traceId(new RunId(run)))
                            .toList());
        });
    }

    /** The role of each run. */
    private static Map<UUID, String> roles(Factory factory) throws Exception {
        var roles = new LinkedHashMap<UUID, String>();
        try (var database = factory.database();
                var rows = database.createStatement()
                        .executeQuery("select id, agent_role from agent_execution.run")) {
            while (rows.next()) {
                roles.put(rows.getObject(1, UUID.class), rows.getString(2));
            }
        }
        return roles;
    }

    /** Each run with its number of attempts. */
    private static Map<UUID, Integer> runs(Factory factory) throws Exception {
        var runs = new LinkedHashMap<UUID, Integer>();
        try (var database = factory.database();
                var rows = database.createStatement()
                        .executeQuery("select id, attempt from agent_execution.run order by requested_at")) {
            while (rows.next()) {
                runs.put(rows.getObject(1, UUID.class), rows.getInt(2));
            }
        }
        return runs;
    }

    private static void verifyMetrics(OtlpReceiver collector) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(collector.sums().stream()
                        .filter(point -> point.metric().equals("asf.work_item.finished")
                                && "done".equals(point.attributes().get("outcome")))
                        .findFirst())
                .hasValueSatisfying(point -> assertThat(point.value()).isEqualTo(1)));
    }

    private void verifyContent(Factory factory, OtlpReceiver collector) {
        assertThat(runTokens).hasSizeGreaterThanOrEqualTo(3);
        var secrets = new ArrayList<>(runTokens);
        secrets.add(factory.operatorToken());
        // The prompt, a file that the agent read, one that it wrote, and an answer of the model.
        secrets.addAll(List.of(PROMPT, FILE_CONTENT, "hello from 0", "report of the coder"));
        assertThat(secrets).allSatisfy(secret -> assertThat(collector.received(secret)).as(secret).isFalse());
        assertThat(collector.received("asf.work_item.id")).isTrue();
    }

    private void verifyHealth(Factory factory) throws Exception {
        for (var service : Factory.Service.values()) {
            for (var probe : new String[] {"liveness", "readiness"}) {
                var url = "http://localhost:" + factory.managementPort(service) + "/actuator/health/" + probe;
                assertThat(status(url)).as(service + " " + probe).isEqualTo(200);
            }
            // The worker has no API port.
            if (service != Factory.Service.WORKER) {
                assertThat(status(factory.url(service) + "/actuator/health")).as(service.name()).isEqualTo(401);
            }
        }
    }

    private int status(String url) throws IOException, InterruptedException {
        return http.send(
                        HttpRequest.newBuilder(URI.create(url)).timeout(Factory.HTTP_TIMEOUT).build(),
                        HttpResponse.BodyHandlers.discarding())
                .statusCode();
    }

    /** Passes the calls of the worker on to the control plane, and keeps the run tokens of the claims. */
    private HttpServer proxy(CompletableFuture<Factory> factory) throws IOException {
        var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            try (exchange) {
                var path = exchange.getRequestURI().getPath();
                var request = HttpRequest.newBuilder(
                                URI.create(factory.join().url(Factory.Service.CONTROL_PLANE) + path))
                        .method(
                                exchange.getRequestMethod(),
                                HttpRequest.BodyPublishers.ofByteArray(
                                        exchange.getRequestBody().readAllBytes()));
                for (var header : List.of("Authorization", "Content-Type", "Accept", "traceparent", "baggage")) {
                    var value = exchange.getRequestHeaders().getFirst(header);
                    if (value != null) {
                        request.header(header, value);
                    }
                }
                var response = http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
                var body = response.body();
                if (path.equals("/runs/claim") && response.statusCode() == 200) {
                    runTokens.add(new JsonMapper().readTree(body).path("token").asString());
                }
                response.headers()
                        .firstValue("Content-Type")
                        .ifPresent(type -> exchange.getResponseHeaders().add("Content-Type", type));
                exchange.sendResponseHeaders(response.statusCode(), body.length == 0 ? -1 : body.length);
                exchange.getResponseBody().write(body);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        server.start();
        return server;
    }

    private static void commit(Path repository) throws Exception {
        var command = List.of(
                "git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qam", "content");
        assertThat(new ProcessBuilder(command).directory(repository.toFile()).start().waitFor()).isZero();
        assertThat(Files.exists(repository.resolve(".git"))).isTrue();
    }
}
