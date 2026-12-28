package dev.asf.execution.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import dev.asf.execution.api.ApplicationRequest;
import dev.asf.execution.api.HttpHeader;
import dev.asf.execution.api.SandboxApplication;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.execution.api.SandboxSpec;
import dev.asf.execution.client.HttpSandboxClient;
import dev.asf.execution.core.ApplicationService;
import dev.asf.execution.core.SandboxFailure;
import dev.asf.execution.core.application.requestapplication.RequestApplicationCommandHandler;
import dev.asf.execution.core.domain.model.ApplicationResponse;
import dev.asf.execution.core.domain.model.Header;
import dev.asf.execution.core.domain.port.ContainerRuntime;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.security.BearerTokenInterceptor;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.security.TokenIssuer;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.SynchronousCommandBus;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.web.client.RestClient;

/** The client and the controller of requests to an application, over HTTP, with a stand-in for the containers. */
@Timeout(60)
class ApplicationOverHttpTest {

    private static final SandboxId ID = new SandboxId(new RunId(UUID.randomUUID()), 1);
    private static final ContainerRuntime CONTAINERS = Mockito.mock(ContainerRuntime.class);

    @TempDir
    static Path directory;

    private static ConfigurableApplicationContext context;
    private static HttpSandboxClient controlPlane;

    @BeforeAll
    static void start() {
        var identities = Identities.in(directory);
        CommandBus commands = new SynchronousCommandBus(
                List.of(new RequestApplicationCommandHandler(new ApplicationService(CONTAINERS))));
        context = new SpringApplicationBuilder(ExecutionApplication.class)
                .initializers(application -> {
                    var beans = (GenericApplicationContext) application;
                    beans.registerBean("testCommands", CommandBus.class, () -> commands, d -> d.setPrimary(true));
                })
                .run(
                        "--server.port=0",
                        "--management.server.port=0",
                        "--asf.sandbox.container-cli=false",
                        "--asf.service-public-keys-dir=" + identities.resolve("public-keys"));
        controlPlane = client("http://localhost:" + context.getEnvironment().getProperty("local.server.port"),
                identities);
    }

    @AfterAll
    static void stop() {
        if (context != null) {
            context.close();
        }
    }

    private static HttpSandboxClient client(String url, Path identities) {
        var issuer = TokenIssuer.read(
                ServiceName.CONTROL_PLANE, identities.resolve("keys/control-plane.key"), Clock.systemUTC());
        return new HttpSandboxClient(RestClient.builder()
                .baseUrl(url)
                .requestInterceptor(new BearerTokenInterceptor(issuer, ServiceName.EXECUTION, Clock.systemUTC()))
                .build());
    }

    @Test
    void passesARequestAndStreamsItsAnswer() throws Exception {
        var goOn = new CountDownLatch(1);
        var later = new InputStream() {
            private final InputStream rest = InputStream.nullInputStream();
            private boolean sent;

            @Override
            public int read() throws IOException {
                if (sent) {
                    return rest.read();
                }
                try {
                    goOn.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    throw new IOException(e);
                }
                sent = true;
                return '!';
            }

            @Override
            public int read(byte[] target, int offset, int length) throws IOException {
                var next = read();
                if (next < 0) {
                    return -1;
                }
                target[offset] = (byte) next;
                return 1;
            }
        };
        Mockito.doAnswer(call -> {
                    var request = (dev.asf.execution.core.domain.model.ApplicationRequest) call.getArgument(1);
                    var first = request.method() + " " + request.path() + " " + request.headers().getFirst().value()
                            + " " + new String(request.body(), StandardCharsets.UTF_8);
                    return new ApplicationResponse(
                            201,
                            List.of(new Header("Set-Cookie", "a=1"), new Header("Set-Cookie", "b=2")),
                            new SequenceInputStream(
                                    new java.io.ByteArrayInputStream(first.getBytes(StandardCharsets.UTF_8)), later));
                })
                .when(CONTAINERS)
                .request(Mockito.anyString(), Mockito.any());
        var request = new ApplicationRequest(
                "POST", "/a?b=c", List.of(new HttpHeader("Host", "h")), "body".getBytes(StandardCharsets.UTF_8));

        try (var response = controlPlane.request(ID, request)) {
            assertThat(response.status()).isEqualTo(201);
            assertThat(response.headers()).containsExactly(
                    new HttpHeader("Set-Cookie", "a=1"), new HttpHeader("Set-Cookie", "b=2"));
            // The beginning arrives while the application is still sending.
            assertThat(new String(response.body().readNBytes(18), StandardCharsets.UTF_8))
                    .isEqualTo("POST /a?b=c h body");
            goOn.countDown();
            assertThat(new String(response.body().readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("!");
        }
    }

    @Test
    void anAnswerThatBreaksOffDoesNotLookWhole() {
        Mockito.doAnswer(_ -> new ApplicationResponse(200, List.of(), new SequenceInputStream(
                        new java.io.ByteArrayInputStream(new byte[100_000]), new InputStream() {
                            @Override
                            public int read() throws IOException {
                                throw new IOException("broke off");
                            }
                        })))
                .when(CONTAINERS)
                .request(Mockito.anyString(), Mockito.any());

        assertThatThrownBy(() -> {
                    try (var response = controlPlane.request(ID, new ApplicationRequest("GET", "/", null, null))) {
                        response.body().readAllBytes();
                    }
                })
                .isInstanceOf(IOException.class);
    }

    @Test
    void aFailureArrivesWithItsReason() {
        Mockito.doThrow(new SandboxFailure(SandboxFailure.Reason.LOST, "The sandbox no longer exists"))
                .when(CONTAINERS)
                .request(Mockito.anyString(), Mockito.any());

        assertThatThrownBy(() -> controlPlane.request(ID, new ApplicationRequest("GET", "/", null, null)))
                .isInstanceOfSatisfying(SandboxException.class, e -> {
                    assertThat(e.reason()).isEqualTo(Reason.LOST);
                    assertThat(e).hasMessage("The sandbox no longer exists");
                });
    }

    @Test
    void anOlderExecutionsRefusalOfThePurposeArrivesWithItsReason() throws IOException {
        var older = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        older.createContext("/", exchange -> {
            var problem = "{\"status\":400,\"detail\":\"There is no purpose PREVIEW\"}".getBytes();
            exchange.getResponseHeaders().add("Content-Type", "application/problem+json");
            exchange.sendResponseHeaders(400, problem.length);
            exchange.getResponseBody().write(problem);
            exchange.close();
        });
        older.start();
        try {
            var client = client("http://127.0.0.1:" + older.getAddress().getPort(), Identities.in(java.nio.file.Files.createDirectories(directory.resolve("o"))));
            var spec = new SandboxSpec(ID, "demo", null, new SandboxApplication(8080, Duration.ofHours(1)));

            assertThatThrownBy(() -> client.create(spec))
                    .isInstanceOfSatisfying(SandboxException.class, e -> {
                        assertThat(e.reason()).isEqualTo(Reason.REJECTED);
                        assertThat(e).hasMessage("There is no purpose PREVIEW");
                    });
        } finally {
            older.stop(0);
        }
    }
}
