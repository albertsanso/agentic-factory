package dev.asf.execution.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.asf.platform.security.BearerTokenInterceptor;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.security.TokenIssuer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        // No container is created: what reaches a handler fails there.
        properties = "asf.sandbox.container-cli=false")
class SecurityConfigurationTest {

    /** Who may do what, as the design of the authentication says. */
    private static final Map<String, Set<ServiceName>> ALLOWED = Map.ofEntries(
            Map.entry("PUT /sandboxes/{runId}/{attempt}", Set.of(ServiceName.CONTROL_PLANE, ServiceName.TOOL_GATEWAY)),
            Map.entry(
                    "POST /sandboxes/{runId}/{attempt}/commands",
                    Set.of(ServiceName.CONTROL_PLANE, ServiceName.TOOL_GATEWAY)),
            Map.entry("DELETE /sandboxes/{runId}/{attempt}", Set.of(ServiceName.CONTROL_PLANE, ServiceName.TOOL_GATEWAY)),
            Map.entry(
                    "PUT /sandboxes/{runId}/{attempt}/merge",
                    Set.of(ServiceName.CONTROL_PLANE, ServiceName.TOOL_GATEWAY)),
            Map.entry("GET /sandboxes/{runId}/{attempt}/conflicts", Set.of(ServiceName.CONTROL_PLANE)),
            Map.entry("GET /repositories", Set.of(ServiceName.CONTROL_PLANE)),
            Map.entry("GET /sandboxes/{runId}/{attempt}/changes", Set.of(ServiceName.CONTROL_PLANE)),
            Map.entry("GET /sandboxes/{runId}/{attempt}/files", Set.of(ServiceName.CONTROL_PLANE)),
            Map.entry("POST /sandboxes/{runId}/{attempt}/egress", Set.of(ServiceName.CONTROL_PLANE)),
            Map.entry("POST /sandboxes/{runId}/{attempt}/application", Set.of(ServiceName.CONTROL_PLANE)),
            Map.entry("POST /sandboxes/{runId}/{attempt}/requests", Set.of(ServiceName.CONTROL_PLANE)));

    private static final List<ServiceName> CALLERS = List.of(
            ServiceName.CONTROL_PLANE, ServiceName.LLM_GATEWAY, ServiceName.TOOL_GATEWAY, ServiceName.AGENT_WORKER);

    @TempDir
    static Path directory;

    private static Path identities;

    private static synchronized Path identities() {
        if (identities == null) {
            identities = Identities.in(directory);
        }
        return identities;
    }

    @DynamicPropertySource
    static void publicKeys(DynamicPropertyRegistry registry) {
        registry.add("asf.service-public-keys-dir", () -> identities().resolve("public-keys").toString());
    }

    @LocalServerPort
    int port;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mappings;

    private int status(String operation, ServiceName caller) {
        var parts = operation.split(" ");
        var client = RestClient.builder().baseUrl("http://localhost:" + port);
        if (caller != null) {
            var issuer = TokenIssuer.read(
                    caller, identities().resolve("keys/" + caller.id() + ".key"), Clock.systemUTC());
            client.requestInterceptor(
                    new BearerTokenInterceptor(issuer, ServiceName.EXECUTION, Clock.systemUTC()));
        }
        var request = client.build()
                .method(HttpMethod.valueOf(parts[0]))
                .uri(parts[1].replace("{runId}", "00000000-0000-0000-0000-000000000001")
                        .replace("{attempt}", "1"));
        if (parts[0].equals("POST")) {
            request.contentType(parts[1].endsWith("/requests")
                    ? MediaType.APPLICATION_OCTET_STREAM
                    : MediaType.APPLICATION_JSON).body("{}");
        }
        return request.exchange((_, response) -> response.getStatusCode().value());
    }

    @Test
    void everyMappingHasARule() {
        var mapped = mappings.getHandlerMethods().keySet().stream()
                .flatMap(mapping -> mapping.getPathPatternsCondition().getPatternValues().stream()
                        .filter(path -> !path.equals("/error"))
                        .flatMap(path -> mapping.getMethodsCondition().getMethods().stream()
                                .map(method -> method + " " + path)))
                .collect(Collectors.toSet());

        assertThat(mapped).isEqualTo(ALLOWED.keySet());
    }

    @Test
    void opensEachOperationOnlyToItsCallers() {
        ALLOWED.forEach((operation, allowed) -> {
            for (var caller : CALLERS) {
                if (allowed.contains(caller)) {
                    assertThat(status(operation, caller)).as(caller + " " + operation).isNotIn(401, 403);
                } else {
                    assertThat(status(operation, caller)).as(caller + " " + operation).isEqualTo(403);
                }
            }
            assertThat(status(operation, null)).as("nobody " + operation).isEqualTo(401);
        });
    }

    @Test
    void onlyTheControlPlaneCreatesASandboxThatIsNotForWork() {
        var path = "PUT /sandboxes/{runId}/{attempt}?repository=demo&purpose=";
        for (var purpose : List.of("SCAN", "scan", "PREVIEW", "other", "WORK&purpose=SCAN")) {
            assertThat(status(path + purpose, ServiceName.TOOL_GATEWAY)).as(purpose).isEqualTo(403);
        }
        assertThat(status(path + "SCAN", ServiceName.CONTROL_PLANE)).isNotIn(401, 403);
        assertThat(status(path + "WORK", ServiceName.TOOL_GATEWAY)).isNotIn(401, 403);
    }

    @Test
    void theCookieOfThePortalIsNoCredentialHere() {
        ALLOWED.keySet().forEach(operation -> {
            var parts = operation.split(" ");
            var status = RestClient.create("http://localhost:" + port)
                    .method(HttpMethod.valueOf(parts[0]))
                    .uri(parts[1].replaceAll("\\{[a-zA-Z]+}", "1"))
                    .header("Cookie", "asf_session=asfs_" + "0".repeat(64))
                    .header("X-Asf-Portal", "1")
                    .exchange((_, response) -> response.getStatusCode().value());
            assertThat(status).as(operation).isEqualTo(401);
        });
    }

    @Test
    void doesNotStartWithoutThePublicKeyOfACaller() throws IOException {
        var keys = Identities.in(Files.createTempDirectory(directory, "other")).resolve("public-keys");
        var missing = keys.resolve("tool-gateway.pub");
        Files.delete(missing);

        assertThatThrownBy(() -> new SpringApplicationBuilder(ExecutionApplication.class)
                        .run(
                                "--server.port=0",
                                "--asf.service-public-keys-dir=" + keys))
                .hasStackTraceContaining("The key file " + missing + " is missing");
    }
}
