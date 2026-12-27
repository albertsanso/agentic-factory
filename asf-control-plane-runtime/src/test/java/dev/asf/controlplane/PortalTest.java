package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Starts the control plane with and without the portal, and again with other users. */
@ExtendWith(OutputCaptureExtension.class)
class PortalTest {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    /** Redirects are looked at, not followed. */
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @TempDir
    static Path directory;

    private static Identities identities;
    private static String token;
    private static Path portal;

    @BeforeAll
    static void prepare() throws IOException {
        POSTGRES.start();
        identities = Identities.in(directory);
        token = identities.addUser("ann", "requester");
        Files.writeString(directory.resolve("outside.txt"), "not for the browser");
        portal = Files.createDirectories(directory.resolve("portal"));
        Files.createDirectories(portal.resolve("assets"));
        Files.writeString(portal.resolve("index.html"), "<!doctype html><title>Portal</title>");
        Files.writeString(portal.resolve("assets/app-1a2b.js"), "'use strict'");
        Files.writeString(portal.resolve("icon.svg"), "<svg xmlns='http://www.w3.org/2000/svg'/>");
    }

    @AfterAll
    static void stopDatabase() {
        POSTGRES.stop();
    }

    @Test
    void servesThePagesWithTheHeadersThatKeepThemApartFromOtherSites() throws Exception {
        try (var factory = start("--asf.portal.dir=" + portal)) {
            for (var page : List.of("/portal/", "/portal/work-items/7c9e6679-7425-40de-944b-e07fc1f90ae7",
                    "/portal/login", "/portal/index.html")) {
                var reply = get(factory, page);
                assertThat(reply.statusCode()).as(page).isEqualTo(200);
                assertThat(reply.body()).as(page).contains("<title>Portal</title>");
                assertThat(header(reply, "Content-Type")).as(page).startsWith("text/html");
                assertThat(header(reply, "Cache-Control")).as(page).contains("no-store");
                assertThat(header(reply, "Content-Security-Policy"))
                        .as(page)
                        .contains("default-src 'none'", "script-src 'self';", "frame-ancestors 'none'")
                        .doesNotContain("unsafe", "http:", "https:", "*");
                assertThat(header(reply, "X-Content-Type-Options")).as(page).isEqualTo("nosniff");
                assertThat(header(reply, "Referrer-Policy")).as(page).isEqualTo("no-referrer");
            }
            var asset = get(factory, "/portal/assets/app-1a2b.js");
            assertThat(asset.statusCode()).isEqualTo(200);
            assertThat(header(asset, "Content-Type")).contains("javascript");
            assertThat(header(asset, "Cache-Control")).contains("max-age=31536000", "immutable");
            assertThat(header(asset, "X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(get(factory, "/portal/icon.svg").body()).startsWith("<svg");
            assertThat(get(factory, "/portal/assets/gone.js").statusCode()).isEqualTo(404);
            for (var path : List.of("/portal", "/")) {
                var moved = get(factory, path);
                assertThat(moved.statusCode()).as(path).isBetween(301, 308);
                assertThat(header(moved, "Location")).as(path).endsWith("/portal/");
            }
        }
    }

    @Test
    void servesNothingFromOutsideTheDirectory() throws Exception {
        try (var factory = start("--asf.portal.dir=" + portal)) {
            for (var path : List.of(
                    "/portal/../outside.txt",
                    "/portal/%2e%2e/outside.txt",
                    "/portal/assets/../../outside.txt",
                    "/portal/assets/%2e%2e/%2e%2e/outside.txt",
                    "/portal/..%2foutside.txt",
                    "/portal/assets/..%5c..%5coutside.txt")) {
                assertThat(get(factory, path).body()).as(path).doesNotContain("not for the browser");
            }
        }
    }

    @Test
    void worksWithoutThePortalAndThenStartsNoSession(CapturedOutput output) throws Exception {
        try (var factory = start()) {
            var api = send(factory, request(factory, "/gates").header("Authorization", "Bearer " + token));
            assertThat(api.statusCode()).isEqualTo(200);
            assertThat(header(api, "X-Content-Type-Options")).isEqualTo("nosniff");
            var refused = signIn(factory, token);
            assertThat(refused.statusCode()).isEqualTo(404);
            assertThat(refused.headers().firstValue("Set-Cookie")).isEmpty();
            assertThat(get(factory, "/portal/").statusCode()).isEqualTo(404);
        }
        assertThat(output).contains("No portal is served").contains("Refused a sign-in").doesNotContain(token);
    }

    @Test
    void doesNotStartWithADirectoryThatHoldsNoPortal() throws IOException {
        var empty = Files.createTempDirectory(directory, "empty");

        assertThatThrownBy(() -> start("--asf.portal.dir=" + empty).close())
                .hasStackTraceContaining("ASF_PORTAL_DIR")
                .hasStackTraceContaining(empty.toString());
    }

    @Test
    void theCookieIsSecureExactlyWithAnHttpsAddress() throws Exception {
        for (var url : List.of("https://factory.example", "http://localhost:8080", "")) {
            try (var factory = start("--asf.portal.dir=" + portal, "--asf.public-url=" + url)) {
                var cookie = header(signIn(factory, token), "Set-Cookie");
                assertThat(cookie).contains("HttpOnly", "SameSite=Strict", "Path=/", "Max-Age=43200");
                assertThat(cookie.contains("; Secure")).as(url).isEqualTo(url.startsWith("https"));
            }
        }
    }

    /** A page under a domain above this one could plant a second one: neither is used. */
    @Test
    void refusesARequestWithTwoSessions() throws Exception {
        try (var factory = start("--asf.portal.dir=" + portal)) {
            var session = cookie(signIn(factory, token));
            var other = cookie(signIn(factory, token));
            assertThat(withSession(factory, session).statusCode()).isEqualTo(200);

            assertThat(withSession(factory, session + "; " + other).statusCode()).isEqualTo(401);
            assertThat(withSession(factory, session + "; asf_session=planted").statusCode()).isEqualTo(401);
        }
    }

    @Test
    void aSessionOutlivesARestartButNotItsUserTheirTokenOrTheirPassword() throws Exception {
        var others = Identities.in(Files.createTempDirectory(directory, "users"));
        var stays = others.addUser("stays", "requester");
        var goes = others.addUser("goes", "requester");
        var changes = others.addUser("changes", "requester");
        var forgets = others.addUser("forgets", "requester");
        var arguments = new String[] {
            "--asf.portal.dir=" + portal, "--asf.users-file=" + others.users()
        };
        String staying;
        String going;
        String changing;
        String forgetting;
        try (var factory = start(arguments)) {
            staying = cookie(signIn(factory, stays));
            going = cookie(signIn(factory, goes));
            changing = cookie(signIn(factory, changes));
            forgetting = cookie(signIn(factory, forgets));
            for (var cookie : List.of(staying, going, changing, forgetting)) {
                assertThat(withSession(factory, cookie).statusCode()).isEqualTo(200);
            }
        }
        try (var factory = start(arguments)) {
            var reply = withSession(factory, going);
            assertThat(reply.statusCode()).isEqualTo(200);
            assertThat(reply.body()).contains("\"name\":\"goes\"", "\"role\":\"requester\"");
        }

        var kept = new ArrayList<String>();
        for (var user : Files.readString(others.users()).split("(?m)(?=^\\s*- )")) {
            if (user.contains("name: \"goes\"")) {
                continue;
            }
            // Another token has another hash.
            kept.add(user.contains("name: \"changes\"")
                    ? user.replaceAll("token-sha256: \"?[0-9a-f]{64}\"?", "token-sha256: \"" + "a".repeat(64) + "\"")
                    : user);
        }
        Files.writeString(others.users(), String.join("", kept));
        others.setPassword("forgets", "a new password");

        try (var factory = start(arguments)) {
            assertThat(withSession(factory, staying).statusCode()).isEqualTo(200);
            assertThat(withSession(factory, going).statusCode()).isEqualTo(401);
            assertThat(withSession(factory, changing).statusCode()).isEqualTo(401);
            assertThat(withSession(factory, forgetting).statusCode()).isEqualTo(401);
            // Whoever is no longer signed in still gets the login screen.
            assertThat(send(factory, request(factory, "/portal/").header("Cookie", going)).statusCode())
                    .isEqualTo(200);
        }
    }

    private static ConfigurableApplicationContext start(String... more) {
        var arguments = new ArrayList<>(List.of(identities.and(
                "--server.port=0",
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                "--asf.workflows-dir=../config/workflows",
                "--asf.agents-dir=../config/agents",
                "--asf.policies-dir=../config/policies",
                "--asf.quality-file=../config/quality.yaml")));
        for (var argument : more) {
            arguments.removeIf(other -> other.startsWith(argument.substring(0, argument.indexOf('=') + 1)));
            arguments.add(argument);
        }
        return new SpringApplicationBuilder(ControlPlaneApplication.class).run(arguments.toArray(String[]::new));
    }

    private static HttpRequest.Builder request(ConfigurableApplicationContext factory, String path) {
        return HttpRequest.newBuilder(
                URI.create("http://localhost:" + factory.getEnvironment().getProperty("local.server.port") + path));
    }

    private static HttpResponse<String> send(ConfigurableApplicationContext factory, HttpRequest.Builder request)
            throws Exception {
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> get(ConfigurableApplicationContext factory, String path) throws Exception {
        return send(factory, request(factory, path));
    }

    private static HttpResponse<String> withSession(ConfigurableApplicationContext factory, String cookie)
            throws Exception {
        return send(factory, request(factory, "/session").header("Cookie", cookie));
    }

    private static HttpResponse<String> signIn(ConfigurableApplicationContext factory, String token)
            throws Exception {
        return send(
                factory,
                request(factory, "/session")
                        .header("X-Asf-Portal", "1")
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString("{\"name\":\"%s\",\"password\":\"%s\"}".formatted(
                                Identities.nameOf(token), Identities.passwordOf(Identities.nameOf(token))))));
    }

    private static String cookie(HttpResponse<String> reply) {
        assertThat(reply.statusCode()).as(reply.body()).isEqualTo(200);
        return header(reply, "Set-Cookie").split(";")[0];
    }

    private static String header(HttpResponse<?> reply, String name) {
        return reply.headers().firstValue(name).orElse("");
    }
}
