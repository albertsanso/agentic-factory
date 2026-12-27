package dev.asf.execution.adapter.process;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.core.ApplicationService;
import dev.asf.execution.core.Previews;
import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.SandboxService;
import dev.asf.execution.core.domain.model.Application;
import dev.asf.execution.core.domain.model.ApplicationRequest;
import dev.asf.execution.core.domain.model.ApplicationStart;
import dev.asf.execution.core.domain.model.Header;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.Purpose;
import dev.asf.execution.core.domain.model.Repository;
import dev.asf.execution.core.domain.model.SandboxKey;
import dev.asf.execution.core.domain.model.Scanner;
import dev.asf.execution.core.domain.model.StartedApplication;
import dev.asf.execution.core.domain.model.StartedApplication.Outcome;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import dev.asf.platform.kernel.RunId;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;

/** Running an application and asking it, on every platform. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class PreviewContract {

    protected static final int PORT = 8080;
    /** Longer than the lifetime that the platforms of the tests give a sandbox, so that it shows which one counts. */
    protected static final Duration LIFETIME = Duration.ofMinutes(30);
    protected static final List<String> LISTED = List.of("registry.test");

    private static final String APPLICATION = """
            import com.sun.net.httpserver.*;
            import java.net.*;
            import java.util.concurrent.Executors;

            public class App {
                public static void main(String[] args) throws Exception {
                    System.out.println("starting");
                    var server = HttpServer.create(new InetSocketAddress(8080), 0);
                    server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
                    server.createContext("/", e -> {
                        try {
                            var path = e.getRequestURI().getPath();
                            if (path.equals("/large")) {
                                var part = new byte[1024 * 1024];
                                for (var i = 0; i < part.length; i++) part[i] = (byte) (i % 251);
                                e.sendResponseHeaders(200, 0);
                                for (var i = 0; i < 20; i++) e.getResponseBody().write(part);
                            } else if (path.equals("/slow")) {
                                e.sendResponseHeaders(200, 0);
                                e.getResponseBody().write("first".getBytes());
                                e.getResponseBody().flush();
                                Thread.sleep(3000);
                                e.getResponseBody().write("second".getBytes());
                            } else {
                                var text = switch (path) {
                                    case "/env" -> System.getenv().toString();
                                    case "/reach" -> reach(e.getRequestURI().getQuery());
                                    case "/echo" -> e.getRequestMethod() + " "
                                            + e.getRequestHeaders().getFirst("Host") + " "
                                            + new String(e.getRequestBody().readAllBytes());
                                    default -> "ok";
                                };
                                var bytes = text.getBytes();
                                e.sendResponseHeaders(200, bytes.length);
                                e.getResponseBody().write(bytes);
                            }
                        } catch (InterruptedException x) {
                            throw new IllegalStateException(x);
                        } finally {
                            e.close();
                        }
                    });
                    server.start();
                }

                static String reach(String address) {
                    var colon = address.lastIndexOf(':');
                    try (var socket = new Socket()) {
                        socket.connect(new InetSocketAddress(
                                address.substring(0, colon), Integer.parseInt(address.substring(colon + 1))), 3000);
                        return "connected";
                    } catch (Exception x) {
                        return "not connected";
                    }
                }
            }
            """;

    private final List<SandboxKey> created = new ArrayList<>();

    @TempDir
    protected static Path repository;

    /** One service for all, as in the process: it counts the open requests. */
    private ApplicationService applications;

    protected abstract ContainerRuntime runtime();

    protected abstract String image();

    protected abstract String doorImage();

    /** Ends what runs in the door of the sandbox to pass requests, as a broken connection would. */
    protected abstract void killDoor(SandboxKey id) throws Exception;

    /** Addresses, as {@code host:port}, that the application of the sandbox must not reach. */
    protected abstract List<String> unreachable(SandboxKey id, SandboxKey other) throws Exception;

    /** Fails if a port of the sandbox or of what belongs to it is open outside. */
    protected abstract void assertNothingPublished(SandboxKey id) throws Exception;

    /** Fails if anything of the sandbox is still there. */
    protected abstract void assertNothingLeftOf(SandboxKey id) throws Exception;

    /** Before the first test: builds what the platform needs. */
    protected void prepare() throws Exception {}

    @BeforeAll
    void createRepository() throws Exception {
        Files.writeString(repository.resolve("App.java"), APPLICATION);
        git(repository, "git", "init", "-q");
        git(repository, "git", "add", ".");
        git(
                repository, "git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "first");
        prepare();
        applications = new ApplicationService(runtime());
    }

    @AfterAll
    void destroyAll() {
        var service = service(List.of());
        created.forEach(service::destroy);
    }

    @Test
    void anApplicationAnswersThroughTheDoorAndOnLocalhost() throws Exception {
        for (var egress : List.of(List.<String>of(), LISTED)) {
            var id = create(egress);

            var started = start(id);

            assertEquals(Outcome.READY, started.outcome(), started.output());
            assertTrue(started.output().contains("starting"), started.output());
            assertEquals("POST p.preview.test hello", ask(id, "POST", "/echo", "p.preview.test", "hello"));
            var local = sh(id, "curl -sS -m 20 http://localhost:8080/health && curl -sS -m 20 http://127.0.0.1:8080/");
            assertEquals("okok", local.stdout(), local.stderr());
            assertNothingPublished(id);
            service(List.of()).destroy(id);
            assertNothingLeftOf(id);
        }
    }

    @Test
    void aStartSaysThatTheApplicationEndedOrDidNotAnswer() {
        var id = create(List.of());

        var ended = applications.start(
                id, new ApplicationStart(List.of("sh", "-c", "echo boom; exit 3"), "/", Duration.ofSeconds(60)));

        assertEquals(Outcome.ENDED, ended.outcome());
        assertEquals(3, ended.exitCode());
        assertTrue(ended.output().contains("boom"), ended.output());

        var waiting = applications.start(
                id, new ApplicationStart(List.of("sh", "-c", "echo waiting; sleep 60"), "/", Duration.ofSeconds(3)));

        assertEquals(Outcome.NOT_READY, waiting.outcome());
        assertTrue(waiting.output().contains("waiting"), waiting.output());
    }

    @Test
    void aLargeAndASlowAnswerArriveAsTheyAreSent() throws Exception {
        var id = create(List.of());
        assertEquals(Outcome.READY, start(id).outcome());

        var expected = new byte[20 * 1024 * 1024];
        for (var i = 0; i < expected.length; i++) {
            expected[i] = (byte) ((i % (1024 * 1024)) % 251);
        }
        try (var response = applications.request(id, get("/large"))) {
            assertArrayEquals(expected, response.body().readAllBytes());
        }

        try (var response = applications.request(id, get("/slow"))) {
            var before = System.nanoTime();
            assertEquals("first", new String(response.body().readNBytes(5), StandardCharsets.UTF_8));
            assertTrue(System.nanoTime() - before < Duration.ofSeconds(2).toNanos(), "not streamed");
            assertEquals("second", new String(response.body().readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @Test
    void manyRequestsArePassedAtOnce() throws Exception {
        var id = create(List.of());
        assertEquals(Outcome.READY, start(id).outcome());

        try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
            var asked = new ArrayList<java.util.concurrent.Future<String>>();
            for (var i = 0; i < ApplicationService.MAX_OPEN_REQUESTS; i++) {
                var text = "n" + i;
                asked.add(threads.submit(() -> ask(id, "POST", "/echo", "x", text)));
            }
            for (var i = 0; i < asked.size(); i++) {
                assertEquals("POST x n" + i, asked.get(i).get());
            }
        }
    }

    @Test
    void afterTheDoorWasKilledTheNextRequestIsAnswered() throws Exception {
        var id = create(List.of());
        assertEquals(Outcome.READY, start(id).outcome());

        killDoor(id);
        Thread.sleep(1000);

        assertEquals("ok", ask(id, "GET", "/", "x", ""));
    }

    @Test
    void theApplicationReachesNothingButItself() throws Exception {
        for (var egress : List.of(List.<String>of(), LISTED)) {
            var id = create(egress);
            var other = create(egress);
            assertEquals(Outcome.READY, start(id).outcome());
            assertEquals(Outcome.READY, start(other).outcome());

            for (var address : unreachable(id, other)) {
                assertEquals("not connected", ask(id, "GET", "/reach?" + address, "x", ""), address);
            }
            var environment = ask(id, "GET", "/env", "x", "");
            assertNotEquals(-1, environment.indexOf("HOME=/tmp"), environment);
            assertEquals(-1, environment.toUpperCase().indexOf("TOKEN"), environment);
        }
    }

    @Test
    void aRemovedSandboxIsLost() throws Exception {
        var id = create(List.of());
        assertEquals(Outcome.READY, start(id).outcome());

        service(List.of()).destroy(id);

        var failure = assertThrows(SandboxFailure.class, () -> applications.request(id, get("/")));
        assertEquals(SandboxFailure.Reason.LOST, failure.reason());
        assertNothingLeftOf(id);
    }

    private static void git(Path directory, String... command) throws Exception {
        var process = new ProcessBuilder(command).directory(directory.toFile()).inheritIO().start();
        assertEquals(0, process.waitFor());
    }

    protected SandboxKey create(List<String> egress) {
        var id = new SandboxKey(new RunId(UUID.randomUUID()), 1);
        created.add(id);
        service(egress).create(id, "demo", null, Purpose.PREVIEW, null, new Application(PORT, LIFETIME));
        return id;
    }

    protected StartedApplication start(SandboxKey id) {
        return applications.start(
                id, new ApplicationStart(List.of("java", "App.java"), "/health", Duration.ofMinutes(2)));
    }

    private static ApplicationRequest get(String path) {
        return new ApplicationRequest("GET", path, List.of(new Header("Host", "x")), null);
    }

    private String ask(SandboxKey id, String method, String path, String host, String body) throws IOException {
        var request = new ApplicationRequest(
                method, path, List.of(new Header("Host", host)), body.getBytes(StandardCharsets.UTF_8));
        try (var response = applications.request(id, request)) {
            assertEquals(200, response.status());
            return new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    protected ProgramResult sh(SandboxKey id, String script) {
        return service(List.of())
                .run(id, new Program(List.of("sh", "-c", script), null, Duration.ofSeconds(60), 100_000));
    }

    private SandboxService service(List<String> egress) {
        return new SandboxService(
                Map.of("demo", new Repository(repository.toString(), image(), egress)),
                new GitSourceControl(),
                runtime(),
                SandboxService.DEFAULT_MAX_CHANGE_BYTES,
                Scanner.NONE,
                new Previews(doorImage(), Duration.ofHours(24)));
    }
}
