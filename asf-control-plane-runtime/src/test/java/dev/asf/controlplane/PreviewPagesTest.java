package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.execution.api.ApplicationRequest;
import dev.asf.execution.api.ApplicationResponse;
import dev.asf.execution.api.HttpHeader;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.preview.core.domain.model.Preview;
import dev.asf.preview.core.domain.model.PreviewVersion;
import dev.asf.preview.core.domain.port.PreviewRepository;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** The pages under the address of a preview, on their own port, with a stand-in for execution. */
@Timeout(120)
class PreviewPagesTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final List<ApplicationRequest> PASSED = new CopyOnWriteArrayList<>();
    private static volatile Supplier<ApplicationResponse> application;

    @TempDir
    static Path directory;

    private static ConfigurableApplicationContext factory;
    private static String token;

    @BeforeAll
    static void start() throws IOException {
        POSTGRES.start();
        var identities = Identities.in(directory);
        token = identities.addUser("ann", "requester");
        var portal = Files.createDirectories(directory.resolve("portal"));
        Files.writeString(portal.resolve("index.html"), "<!doctype html><title>Portal</title>");
        SandboxApi sandboxes = (SandboxApi) Proxy.newProxyInstance(
                PreviewPagesTest.class.getClassLoader(), new Class<?>[] {SandboxApi.class}, (proxy, method, arguments) -> {
                    switch (method.getName()) {
                        case "repositories" -> {
                            return List.of("demo");
                        }
                        case "request" -> {
                            PASSED.add((ApplicationRequest) arguments[1]);
                            return application.get();
                        }
                        case "toString" -> {
                            return "stand-in";
                        }
                        case "hashCode" -> {
                            return System.identityHashCode(proxy);
                        }
                        case "equals" -> {
                            return proxy == arguments[0];
                        }
                        default -> throw new SandboxException(SandboxException.Reason.UNAVAILABLE, "not here");
                    }
                });
        var arguments = new ArrayList<>(List.of(identities.and(
                "--server.port=0",
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                "--asf.workflows-dir=../config/workflows",
                "--asf.agents-dir=../config/agents",
                "--asf.policies-dir=../config/policies",
                "--asf.quality-file=../config/quality.yaml",
                "--asf.portal.dir=" + portal,
                "--asf.sandbox.repositories.demo.url=/nowhere")));
        factory = new SpringApplicationBuilder(ControlPlaneApplication.class)
                .initializers(context -> ((GenericApplicationContext) context)
                        .registerBean("standInSandboxes", SandboxApi.class, () -> sandboxes, d -> d.setPrimary(true)))
                .run(arguments.toArray(String[]::new));
    }

    @AfterAll
    static void stop() {
        if (factory != null) {
            factory.close();
        }
        POSTGRES.stop();
    }

    @Test
    void aTicketWorksOnceAndForSixtySecondsAndOnlyASessionGetsOne() throws Exception {
        var work = previewOfNewWork();
        var session = signIn();

        var withToken = send(api("/work-items/" + work + "/preview/visits")
                .header("Authorization", "Bearer " + token)
                .POST(HttpRequest.BodyPublishers.noBody()));
        assertThat(withToken.statusCode()).isEqualTo(409);

        var link = visit(work, session);
        var first = preview(link.getHost(), "GET", path(link), List.of());
        assertThat(first.status).isEqualTo(303);
        assertThat(first.header("set-cookie")).containsExactly(
                first.header("set-cookie").getFirst());
        assertThat(first.header("set-cookie").getFirst())
                .startsWith("asf_preview=")
                .contains("HttpOnly", "SameSite=Lax", "Path=/")
                .doesNotContain("Domain", "Secure");
        var again = preview(link.getHost(), "GET", path(link), List.of());
        assertThat(again.status).isEqualTo(404);
        assertThat(again.header("set-cookie")).isEmpty();

        var late = visit(work, session);
        jdbc().sql("update preview.visit set ticket_expires = now() - interval '1 second' where cookie_sha256 is null")
                .update();
        assertThat(preview(late.getHost(), "GET", path(late), List.of()).status).isEqualTo(404);

        var ttl = visit(work, session);
        var expires = jdbc().sql("select extract(epoch from max(ticket_expires) - now()) from preview.visit")
                .query(Double.class)
                .single();
        assertThat(expires).isBetween(50.0, 60.0);
        assertThat(ttl.getQuery()).startsWith("ticket=");
    }

    @Test
    void passesTheRequestAndTheAnswerAsAPreviewMust() throws Exception {
        var work = previewOfNewWork();
        var host = host(work);
        var cookie = enter(work, signIn());
        application = () -> answer(
                200,
                List.of(
                        new HttpHeader("Set-Cookie", "a=1; Domain=preview.localhost; Path=/"),
                        new HttpHeader("Set-Cookie", "asf_session=stolen"),
                        new HttpHeader("Content-Security-Policy", "img-src 'none'"),
                        new HttpHeader("Cache-Control", "max-age=60")),
                "hello");
        PASSED.clear();

        var reply = preview(host, "POST", "/a?b=c", List.of(
                "Cookie: asf_session=s; mine=1; " + cookie + "; __Host-asf_preview=x",
                "X-Forwarded-Proto: https",
                "Content-Length: 4"), "body");

        assertThat(reply.status).isEqualTo(200);
        assertThat(reply.body).isEqualTo("hello");
        var passed = PASSED.getFirst();
        assertThat(passed.method()).isEqualTo("POST");
        assertThat(passed.path()).isEqualTo("/a?b=c");
        assertThat(new String(passed.body(), StandardCharsets.UTF_8)).isEqualTo("body");
        assertThat(passed.headers())
                .contains(new HttpHeader("Host", host), new HttpHeader("X-Forwarded-Proto", "http"))
                .filteredOn(h -> h.name().equalsIgnoreCase("cookie"))
                .containsExactly(new HttpHeader("Cookie", "mine=1"));
        assertThat(reply.header("set-cookie")).containsExactly("a=1; Path=/");
        assertThat(reply.header("content-security-policy"))
                .contains("img-src 'none'")
                .anyMatch(policy -> policy.startsWith("default-src 'self'"));
        assertThat(reply.header("cache-control")).containsExactly("no-store");
        assertThat(reply.header("clear-site-data")).containsExactly("\"cache\", \"storage\"");

        var second = preview(host, "GET", "/", List.of("Cookie: " + cookie));
        assertThat(second.header("clear-site-data")).isEmpty();

        var previews = factory.getBean(PreviewRepository.class);
        previews.update(previews.findLive(work).orElseThrow().id(), current -> {
            current.show(PreviewVersion.ofBranch("next"));
            current.ready(2);
        });
        assertThat(preview(host, "GET", "/", List.of("Cookie: " + cookie)).header("clear-site-data")).hasSize(1);
    }

    @Test
    void refusesOtherProtocolsAndServiceWorkers() throws Exception {
        var work = previewOfNewWork();
        var cookie = enter(work, signIn());
        application = () -> answer(200, List.of(), "x");
        PASSED.clear();

        var upgrade = preview(host(work), "GET", "/", List.of(
                "Cookie: " + cookie, "Upgrade: websocket", "Connection: Upgrade"));
        var worker = preview(host(work), "GET", "/sw.js", List.of("Cookie: " + cookie, "Service-Worker: script"));

        assertThat(upgrade.status).isEqualTo(501);
        assertThat(worker.status).isEqualTo(403);
        assertThat(PASSED).isEmpty();
    }

    @Test
    void everyRefusalIsTheSameAnswerAndASignOutOrAnEndedSessionIsOne() throws Exception {
        var work = previewOfNewWork();
        var host = host(work);
        var session = signIn();
        var cookie = enter(work, session);
        application = () -> answer(200, List.of(), "x");

        var nothing = preview(host(new WorkItemId(UUID.randomUUID())), "GET", "/", List.of("Cookie: " + cookie));
        var refusals = new ArrayList<Reply>();
        refusals.add(preview(host, "GET", "/", List.of()));
        refusals.add(preview("localhost", "GET", "/", List.of("Cookie: " + cookie)));
        refusals.add(preview(host, "GET", "/", List.of("Cookie: asf_preview=unknown")));
        refusals.add(preview(host, "GET", "/", List.of("Cookie: " + cookie + "; " + cookie)));
        refusals.add(preview(host, "GET", "/.asf-preview/enter?ticket=unknown", List.of()));
        assertThat(preview(host, "GET", "/", List.of("Cookie: " + cookie)).status).isEqualTo(200);

        var signedOut = send(api("/session")
                .header("Cookie", session)
                .header("X-Asf-Portal", "1")
                .DELETE());
        assertThat(signedOut.statusCode()).isEqualTo(204);
        refusals.add(preview(host, "GET", "/", List.of("Cookie: " + cookie)));

        var other = enter(work, signIn());
        jdbc().sql("update portal.session set ends_at = now() - interval '1 second'").update();
        refusals.add(preview(host, "GET", "/", List.of("Cookie: " + other)));

        assertThat(refusals).allSatisfy(reply -> {
            assertThat(reply.status).isEqualTo(nothing.status).isEqualTo(404);
            assertThat(reply.body).isEqualTo(nothing.body);
            assertThat(reply.headersWithoutDate()).isEqualTo(nothing.headersWithoutDate());
        });
    }

    @Test
    void theTwoPortsServeNothingOfEachOther() throws Exception {
        var work = previewOfNewWork();
        var host = host(work);

        for (var path : List.of("/work-items", "/session", "/portal/", "/actuator/health")) {
            var reply = preview(host, "GET", path, List.of("Authorization: Bearer " + token));
            assertThat(reply.status).as(path).isEqualTo(404);
            assertThat(reply.body).as(path).contains("No preview is open here");
        }
        var onTheApi = send(api("/.asf-preview/enter?ticket=x").header("Host-Of", host).GET());
        assertThat(onTheApi.statusCode()).isIn(401, 403);
        assertThat(onTheApi.body()).doesNotContain("preview is open");
    }

    @Test
    void slowAnswersHoldUpNeitherTheApiNorItsDatabaseConnections() throws Exception {
        var work = previewOfNewWork();
        var cookie = enter(work, signIn());
        var release = new CountDownLatch(1);
        application = () -> new ApplicationResponse(200, List.of(), new InputStream() {
            @Override
            public int read() {
                try {
                    release.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return -1;
            }
        });
        var sockets = new ArrayList<Socket>();
        try {
            // More than the connections of the database pool.
            for (var i = 0; i < 30; i++) {
                sockets.add(open(host(work), "GET", "/", List.of("Cookie: " + cookie), ""));
            }
            var reply = send(api("/work-items")
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + token)
                    .GET());
            assertThat(reply.statusCode()).isEqualTo(200);
        } finally {
            release.countDown();
            for (var socket : sockets) {
                socket.close();
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static ApplicationResponse answer(int status, List<HttpHeader> headers, String body) {
        return new ApplicationResponse(
                status, headers, new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
    }

    private static JdbcClient jdbc() {
        return factory.getBean(JdbcClient.class);
    }

    /** A submitted intent whose preview runs; in the future, so that the sweep leaves it alone. */
    private static WorkItemId previewOfNewWork() throws Exception {
        var submitted = send(api("/intents")
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "{\"repository\":\"demo\",\"text\":\"Something\"}")));
        assertThat(submitted.statusCode()).as(submitted.body()).isBetween(200, 202);
        var matched = java.util.regex.Pattern.compile("[0-9a-f]{8}-[0-9a-f-]{27}").matcher(
                submitted.body() + submitted.headers().firstValue("Location").orElse(""));
        assertThat(matched.find()).isTrue();
        var work = new WorkItemId(UUID.fromString(matched.group()));
        var previews = factory.getBean(PreviewRepository.class);
        var preview = Preview.start(
                UUID.randomUUID(), work, "demo", "ann", PreviewVersion.ofChange("abc"),
                Instant.now().plus(Duration.ofDays(1)), Duration.ofHours(1));
        assertThat(previews.insert(preview, 100)).isEqualTo(PreviewRepository.Outcome.CREATED);
        previews.update(preview.id(), current -> current.ready(1));
        return work;
    }

    private static HttpRequest.Builder api(String path) {
        return HttpRequest.newBuilder(URI.create(
                "http://localhost:" + factory.getEnvironment().getProperty("local.server.port") + path));
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String signIn() throws Exception {
        var reply = send(api("/session")
                .header("X-Asf-Portal", "1")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"name\":\"ann\",\"password\":\"%s\"}"
                        .formatted(Identities.passwordOf("ann")))));
        assertThat(reply.statusCode()).isEqualTo(200);
        return reply.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
    }

    private static URI visit(WorkItemId work, String session) throws Exception {
        var reply = send(api("/work-items/" + work + "/preview/visits")
                .header("Cookie", session)
                .header("X-Asf-Portal", "1")
                .POST(HttpRequest.BodyPublishers.noBody()));
        assertThat(reply.statusCode()).as(reply.body()).isEqualTo(200);
        return URI.create(reply.body().replaceAll(".*\"url\":\"([^\"]+)\".*", "$1"));
    }

    private static String enter(WorkItemId work, String session) throws Exception {
        var link = visit(work, session);
        var entered = preview(link.getHost(), "GET", path(link), List.of());
        assertThat(entered.status).isEqualTo(303);
        return entered.header("set-cookie").getFirst().split(";")[0];
    }

    private static String path(URI link) {
        return link.getRawPath() + "?" + link.getRawQuery();
    }

    private static String host(WorkItemId work) {
        return "p-" + work + ".preview.localhost";
    }

    private record Reply(int status, List<String[]> headers, String body) {

        List<String> header(String name) {
            return headers.stream().filter(h -> h[0].equals(name)).map(h -> h[1]).toList();
        }

        List<String> headersWithoutDate() {
            return headers.stream().filter(h -> !h[0].equals("date")).map(h -> h[0] + ": " + h[1]).toList();
        }
    }

    private static Socket open(String host, String method, String path, List<String> headers, String body)
            throws IOException {
        var socket = new Socket("127.0.0.1", factory.getBean(PreviewConnector.class).port());
        var request = new StringBuilder(method + " " + path + " HTTP/1.1\r\nHost: " + host + "\r\n");
        headers.forEach(header -> request.append(header).append("\r\n"));
        if (headers.stream().noneMatch(h -> h.startsWith("Connection:"))) {
            request.append("Connection: close\r\n");
        }
        socket.getOutputStream().write((request + "\r\n" + body).getBytes(StandardCharsets.ISO_8859_1));
        socket.getOutputStream().flush();
        return socket;
    }

    private static Reply preview(String host, String method, String path, List<String> headers) throws IOException {
        return preview(host, method, path, headers, "");
    }

    /** With a socket, as the client of Java does not let a test choose the host. */
    private static Reply preview(String host, String method, String path, List<String> headers, String body)
            throws IOException {
        try (var socket = open(host, method, path, headers, body)) {
            socket.setSoTimeout(20_000);
            var in = socket.getInputStream();
            var status = Integer.parseInt(line(in).split(" ")[1]);
            var answered = new ArrayList<String[]>();
            for (var line = line(in); !line.isEmpty(); line = line(in)) {
                var colon = line.indexOf(':');
                answered.add(new String[] {
                    line.substring(0, colon).toLowerCase(Locale.ROOT), line.substring(colon + 1).strip()
                });
            }
            var content = new ByteArrayOutputStream();
            if (answered.stream().anyMatch(h -> h[0].equals("transfer-encoding") && h[1].equals("chunked"))) {
                for (var size = Integer.parseInt(line(in), 16); size > 0; size = Integer.parseInt(line(in), 16)) {
                    content.write(in.readNBytes(size));
                    line(in);
                }
            } else {
                var length = answered.stream()
                        .filter(h -> h[0].equals("content-length"))
                        .map(h -> Integer.parseInt(h[1]))
                        .findFirst();
                content.write(length.isPresent() ? in.readNBytes(length.get()) : in.readAllBytes());
            }
            return new Reply(status, answered, content.toString(StandardCharsets.UTF_8));
        }
    }

    private static String line(InputStream in) throws IOException {
        var line = new ByteArrayOutputStream();
        for (var next = in.read(); next >= 0 && next != '\n'; next = in.read()) {
            line.write(next);
        }
        return line.toString(StandardCharsets.ISO_8859_1).replace("\r", "");
    }
}
