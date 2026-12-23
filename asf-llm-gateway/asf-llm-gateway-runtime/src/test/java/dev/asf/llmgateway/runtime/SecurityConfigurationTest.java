package dev.asf.llmgateway.runtime;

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
        properties = {
            "asf.llm.prices-file=../../config/model-prices.yaml",
            // Nothing listens there, so no call gets further than the budget check.
            "asf.control-plane-url=http://localhost:1"
        })
class SecurityConfigurationTest {

    /** Who may do what, as the design of the authentication says. */
    private static final Map<String, Set<ServiceName>> ALLOWED = Map.ofEntries(
            Map.entry("POST /completions", Set.of(ServiceName.AGENT_WORKER)));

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
        registry.add("asf.service-key-file", () -> identities().resolve("keys/llm-gateway.key").toString());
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
                    new BearerTokenInterceptor(issuer, ServiceName.LLM_GATEWAY, Clock.systemUTC()));
        }
        var request = client.build()
                .method(HttpMethod.valueOf(parts[0]))
                .uri(parts[1].replace("{runId}", "00000000-0000-0000-0000-000000000001")
                        .replace("{attempt}", "1"));
        if (parts[0].equals("POST")) {
            request.contentType(MediaType.APPLICATION_JSON).body("{}");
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
        var missing = keys.resolve("agent-worker.pub");
        Files.delete(missing);

        assertThatThrownBy(() -> new SpringApplicationBuilder(LlmGatewayApplication.class)
                        .run(
                                "--server.port=0",
                                "--asf.llm.prices-file=../../config/model-prices.yaml",
                                "--asf.service-key-file=" + keys.resolveSibling("keys/llm-gateway.key"),
                                "--asf.service-public-keys-dir=" + keys))
                .hasStackTraceContaining("The key file " + missing + " is missing");
    }
}
