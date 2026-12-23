package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import dev.asf.agentexecution.core.RunClaim;
import dev.asf.agentexecution.core.application.cancelruns.CancelRunsCommand;
import dev.asf.agentexecution.core.application.claimrun.ClaimRunCommand;
import dev.asf.agentexecution.core.application.failexhaustedruns.FailExhaustedRunsCommand;
import dev.asf.agentexecution.core.application.finishrun.FinishRunCommand;
import dev.asf.agentexecution.core.application.openworkspace.OpenWorkspaceCommand;
import dev.asf.agentexecution.core.application.requestrun.RequestRunCommand;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.observability.RunTrace;
import dev.asf.platform.observability.Telemetry;
import dev.asf.platform.security.ServiceName;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import org.albertsanso.commons.command.CommandBus;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The traces of runs that the control plane writes, with the test in the role of the worker. */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            // Nothing is to happen to the runs but what the test does.
            "asf.outbox.poll-interval=1h",
            "asf.run-lease=200ms",
            "asf.run-max-attempts=3",
            "asf.exhausted-runs.sweep-interval=1h",
            "asf.workflows-dir=../config/workflows",
            "asf.agents-dir=../config/agents",
            "asf.policies-dir=../config/policies",
            "asf.quality-file=../config/quality.yaml"
        })
@DirtiesContext
class RunTracesTest {

    @TestConfiguration
    static class Beans {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17-alpine");
        }

        @Bean
        InMemorySpanExporter spans() {
            return InMemorySpanExporter.create();
        }
    }

    /** The trace context of each call of the execution process, as "path traceparent". */
    private static final ConcurrentLinkedQueue<String> EXECUTION_CALLS = new ConcurrentLinkedQueue<>();

    private static final HttpServer EXECUTION = execution();

    @TempDir
    static Path directory;

    private static Identities identities;

    private static synchronized Identities identities() {
        if (identities == null) {
            identities = Identities.in(directory);
        }
        return identities;
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add("asf.service-key-file", () -> identities().keyFile(ServiceName.CONTROL_PLANE).toString());
        registry.add("asf.service-public-keys-dir", () -> identities().publicKeys().toString());
        registry.add("asf.users-file", () -> identities().users().toString());
        registry.add("asf.execution-url", () -> "http://127.0.0.1:" + EXECUTION.getAddress().getPort());
    }

    private static HttpServer execution() {
        try {
            var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", exchange -> {
                EXECUTION_CALLS.add(exchange.getRequestURI().getPath() + " "
                        + exchange.getRequestHeaders().getFirst("traceparent"));
                if (exchange.getRequestMethod().equals("GET")) {
                    var body = "diff".getBytes();
                    exchange.getResponseHeaders().add("Content-Type", "application/octet-stream");
                    exchange.getResponseHeaders().add("X-Base-Commit", "abc");
                    exchange.sendResponseHeaders(200, body.length);
                    exchange.getResponseBody().write(body);
                } else {
                    exchange.sendResponseHeaders(204, -1);
                }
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

    @Autowired
    CommandBus commands;

    @Autowired
    InMemorySpanExporter exporter;

    @Autowired
    SdkTracerProvider tracing;

    @BeforeEach
    void forget() {
        flush();
        exporter.reset();
        EXECUTION_CALLS.clear();
    }

    @Test
    void aRunThatSucceedsHasOneSpanAndOneForItsAttempt() {
        var before = Instant.now();
        var workItem = new WorkItemId(UUID.randomUUID());
        var run = request(workItem);
        var claim = claim();
        commands.push(new OpenWorkspaceCommand(run, claim.attempt()));
        commands.push(new FinishRunCommand(run, 1, new RunOutcome.Succeeded("done", "output")));
        // Reported twice, as a worker does that got no answer.
        commands.push(new FinishRunCommand(run, 1, new RunOutcome.Succeeded("done", "output")));

        var spans = spansOf(run);
        var whole = one(spans, "run");
        var attempt = one(spans, "attempt");
        assertThat(whole.getSpanId()).isEqualTo(RunTrace.runSpanId(run));
        assertThat(attempt.getParentSpanId()).isEqualTo(whole.getSpanId());
        assertThat(attempt.getStartEpochNanos())
                .isBetween(whole.getStartEpochNanos() - TimeUnit.SECONDS.toNanos(1), attempt.getEndEpochNanos());
        assertThat(whole.getStartEpochNanos())
                .isBetween(nanos(before.minusSeconds(1)), nanos(Instant.now()));
        assertThat(whole.getAttributes().get(Telemetry.RUN_STATUS)).isEqualTo("SUCCEEDED");
        assertThat(attempt.getAttributes().get(Telemetry.ATTEMPT_OUTCOME)).isEqualTo("SUCCEEDED");
        for (var span : spans) {
            assertThat(span.getAttributes().get(Telemetry.WORK_ITEM_ID)).isEqualTo(workItem.value().toString());
            assertThat(span.getAttributes().get(Telemetry.STAGE)).isEqualTo("implement");
            assertThat(span.getAttributes().get(Telemetry.AGENT_ROLE)).isEqualTo("coder");
        }
        for (var step : new String[] {"claim run", "report result"}) {
            assertThat(one(spans, step).getParentSpanId()).as(step).isEqualTo(attempt.getSpanId());
        }
        // Taking the proxy's records, collecting the changes and removing the sandbox belong to the trace of the run.
        assertThat(EXECUTION_CALLS).hasSize(3).allSatisfy(call -> assertThat(call)
                .contains("/sandboxes/")
                .contains("00-" + RunTrace.traceId(run) + "-"));
    }

    @Test
    void aRunThatFoundDefectsHasItsSpans() {
        var run = request(new WorkItemId(UUID.randomUUID()));
        claim();
        commands.push(new FinishRunCommand(run, 1, new RunOutcome.DefectsFound("broken", "findings")));

        var spans = spansOf(run);
        assertThat(one(spans, "run").getAttributes().get(Telemetry.RUN_STATUS)).isEqualTo("DEFECTS_FOUND");
        assertThat(one(spans, "attempt").getStatus().getStatusCode()).isEqualTo(StatusCode.UNSET);
    }

    @Test
    void aRunWhoseWorkersDisappearHasASpanForEachAttempt() throws InterruptedException {
        var run = request(new WorkItemId(UUID.randomUUID()));
        for (int attempt = 1; attempt <= 3; attempt++) {
            assertThat(claim().attempt()).isEqualTo(attempt);
            Thread.sleep(300);
        }
        commands.push(new FailExhaustedRunsCommand());
        commands.push(new FailExhaustedRunsCommand());

        var spans = spansOf(run);
        var whole = one(spans, "run");
        assertThat(whole.getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
        assertThat(whole.getAttributes().get(Telemetry.RUN_STATUS)).isEqualTo("FAILED");
        var attempts = spans.stream().filter(span -> span.getName().equals("attempt")).toList();
        assertThat(attempts).hasSize(3).allSatisfy(attempt -> {
            assertThat(attempt.getAttributes().get(Telemetry.ATTEMPT_OUTCOME)).isEqualTo("LEASE_LOST");
            assertThat(attempt.getStatus().getStatusCode()).isEqualTo(StatusCode.ERROR);
            // Ends when its lease did.
            assertThat(attempt.getEndEpochNanos() - attempt.getStartEpochNanos())
                    .isBetween(TimeUnit.MILLISECONDS.toNanos(199), TimeUnit.MILLISECONDS.toNanos(201));
        });
        assertThat(attempts).extracting(SpanData::getSpanId)
                .containsExactlyInAnyOrder(
                        RunTrace.attemptSpanId(run, 1),
                        RunTrace.attemptSpanId(run, 2),
                        RunTrace.attemptSpanId(run, 3));
    }

    @Test
    void cancelledRunsHaveTheirSpansOnce() {
        var workItem = new WorkItemId(UUID.randomUUID());
        var running = request(workItem);
        claim();
        var queued = request(workItem);

        commands.push(new CancelRunsCommand(workItem));
        commands.push(new CancelRunsCommand(workItem));

        var spans = spansOf(running);
        assertThat(one(spans, "run").getAttributes().get(Telemetry.RUN_STATUS)).isEqualTo("CANCELLED");
        assertThat(one(spans, "attempt").getAttributes().get(Telemetry.ATTEMPT_OUTCOME)).isEqualTo("CANCELLED");
        assertThat(spansOf(queued)).extracting(SpanData::getName).containsExactly("run");
    }

    private RunId request(WorkItemId workItem) {
        var run = new RunId(UUID.randomUUID());
        commands.push(new RequestRunCommand(run, new RunTask(workItem, "implement", "coder", "demo", "Do it")));
        return run;
    }

    private RunClaim claim() {
        var response = commands.push(new ClaimRunCommand());
        assertThat(response.isSuccess()).isTrue();
        return (RunClaim) response.getResponse();
    }

    private List<SpanData> spansOf(RunId run) {
        flush();
        return exporter.getFinishedSpanItems().stream()
                .filter(span -> span.getTraceId().equals(RunTrace.traceId(run)))
                // The calls of the execution process have spans of the HTTP client too.
                .filter(span -> !span.getName().startsWith("http"))
                .toList();
    }

    private void flush() {
        tracing.forceFlush().join(10, TimeUnit.SECONDS);
    }

    private static SpanData one(List<SpanData> spans, String name) {
        var named = spans.stream().filter(span -> span.getName().equals(name)).toList();
        assertThat(named).as(name).hasSize(1);
        return named.getFirst();
    }

    private static long nanos(Instant instant) {
        return instant.getEpochSecond() * 1_000_000_000L + instant.getNano();
    }
}
