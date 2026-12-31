package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.execution.api.SandboxApi;
import dev.asf.workmanagement.core.application.advancecampaigns.AdvanceCampaignsCommand;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The endpoints of campaigns over HTTP, and what a requester sees of a campaign on its work item. */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "asf.outbox.poll-interval=PT1H",
            // Moved on by the test itself, and no search is made: nothing here executes.
            "asf.campaigns.interval=PT1H",
            "asf.campaigns.search-interval=PT1H",
            "asf.agents-dir=../config/agents",
            "asf.workflows-dir=../config/workflows",
            "asf.policies-dir=../config/policies",
            "asf.quality-file=../config/quality.yaml",
            "asf.sandbox.repositories.pr.github=acme/pr",
            "asf.sandbox.repositories.pr.base=main",
            "asf.sandbox.repositories.other.github=acme/other",
            "asf.sandbox.repositories.other.base=main",
            "asf.github.app-id=1234",
            "asf.github.poll-interval=PT10M"
        })
class CampaignSliceTest {

    @TestConfiguration
    static class Beans {

        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17-alpine");
        }

        @Bean
        @Primary
        SandboxApi repositoriesOnly() {
            return (SandboxApi) java.lang.reflect.Proxy.newProxyInstance(
                    SandboxApi.class.getClassLoader(), new Class<?>[] {SandboxApi.class},
                    (proxy, method, arguments) -> {
                        if (method.getDeclaringClass() == Object.class) {
                            return switch (method.getName()) {
                                case "hashCode" -> System.identityHashCode(proxy);
                                case "equals" -> proxy == arguments[0];
                                default -> "repositories only";
                            };
                        }
                        if (method.getName().equals("repositories")) {
                            return List.of("demo", "other", "pr");
                        }
                        throw new UnsupportedOperationException(method.getName());
                    });
        }
    }

    @TempDir
    static Path directory;

    private static Identities identities;
    private static String operator;
    private static String requester;

    private static synchronized Identities identities() {
        if (identities == null) {
            identities = Identities.in(directory);
            operator = identities.addUser("olga", "operator");
            requester = identities.addUser("rick", "requester");
        }
        return identities;
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) {
        registry.add(
                "asf.service-key-file",
                () -> identities().keyFile(dev.asf.platform.security.ServiceName.CONTROL_PLANE).toString());
        registry.add("asf.service-public-keys-dir", () -> identities().publicKeys().toString());
        registry.add("asf.users-file", () -> identities().users().toString());
        registry.add("asf.github.app-key-file", () -> appKey().toString());
    }

    /** Nothing is delivered here, but a repository with {@code github} needs the App to be set. */
    private static Path appKey() {
        try {
            var generator = java.security.KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            var pem = "-----BEGIN PRIVATE KEY-----\n"
                    + java.util.Base64.getMimeEncoder(64, "\n".getBytes())
                            .encodeToString(generator.generateKeyPair().getPrivate().getEncoded())
                    + "\n-----END PRIVATE KEY-----\n";
            return java.nio.file.Files.writeString(directory.resolve("app.pem"), pem);
        } catch (java.security.GeneralSecurityException | java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    private CommandBus commands;

    private final JsonMapper json = new JsonMapper();

    private record Reply(int status, JsonNode body) {}

    private Reply call(String token, HttpMethod method, String path, Object body) {
        var client = RestClient.builder()
                .baseUrl("http://127.0.0.1:" + port)
                .defaultHeader("Authorization", "Bearer " + token)
                .build();
        var request = client.method(method).uri(path);
        var spec = body == null ? request : request.body(body);
        return spec.exchange((_, response) -> {
            var text = new String(response.getBody().readAllBytes());
            return new Reply(
                    response.getStatusCode().value(), text.isEmpty() ? null : json.readTree(text));
        });
    }

    private static Map<String, Object> campaign(Object criterion) {
        return Map.of(
                "title", "Update the logging library",
                "instructions", "Move to 2.25",
                "criteria", List.of("No older version is left"),
                "search", criterion);
    }

    @Test
    void anOperatorDescribesStartsAndFollowsACampaignAndARequesterSeesItsTitleAlone() {
        var dependency = Map.of("kind", "dependency", "ecosystem", "Maven", "name", "a:b", "version", "2.25");

        assertThat(call(requester, HttpMethod.POST, "/campaigns", campaign(dependency)).status()).isEqualTo(403);
        assertThat(call(operator, HttpMethod.POST, "/campaigns", campaign(Map.of("kind", "nonsense"))).status())
                .isEqualTo(400);
        assertThat(call(operator, HttpMethod.POST, "/campaigns", Map.of("title", "x")).status()).isEqualTo(400);

        var created = call(operator, HttpMethod.POST, "/campaigns", campaign(dependency));
        assertThat(created.status()).isEqualTo(201);
        var id = created.body().path("id").asString();
        assertThat(created.body().path("limits").path("maxOpen").asInt()).isEqualTo(10);
        assertThat(created.body().path("repositories").size()).isEqualTo(3);

        var targets = Map.of("revision", 1, "targets", List.of("demo"), "pilot", List.of("demo"));
        var refused = call(operator, HttpMethod.PUT, "/campaigns/" + id + "/targets", targets);
        assertThat(refused.status()).isEqualTo(400);
        assertThat(refused.body().path("error").asString()).contains("does not deliver");

        var chosen = call(operator, HttpMethod.PUT, "/campaigns/" + id + "/targets",
                Map.of("revision", 1, "targets", List.of("pr", "other"), "pilot", List.of("pr")));
        assertThat(chosen.status()).isEqualTo(200);
        assertThat(call(operator, HttpMethod.POST, "/campaigns/" + id + "/start", Map.of("revision", 1)).status())
                .isEqualTo(409);
        assertThat(call(operator, HttpMethod.POST, "/campaigns/" + UUID.randomUUID() + "/start",
                        Map.of("revision", 1))
                .status())
                .isEqualTo(404);
        assertThat(call(operator, HttpMethod.POST, "/campaigns/" + id + "/start",
                        Map.of("revision", chosen.body().path("revision").asInt()))
                .status())
                .isEqualTo(200);
        commands.push(new AdvanceCampaignsCommand());

        var running = call(operator, HttpMethod.GET, "/campaigns/" + id, null).body();
        assertThat(running.path("status").asString()).isEqualTo("RUNNING");
        assertThat(call(operator, HttpMethod.GET, "/campaigns", null).body().get(0).path("open").asInt())
                .isEqualTo(1);
        var workItem = running.path("repositories").valueStream()
                .filter(repository -> repository.path("name").asString().equals("pr"))
                .findFirst()
                .orElseThrow()
                .path("workItemId")
                .asString();

        var seen = call(requester, HttpMethod.GET, "/work-items/" + workItem, null);
        assertThat(seen.status()).isEqualTo(200);
        assertThat(seen.body().path("campaign").path("title").asString()).isEqualTo("Update the logging library");
        assertThat(seen.body().path("campaign").propertyNames()).containsExactlyInAnyOrder("id", "title");
        assertThat(seen.body().toString()).doesNotContain("\"other\"", "acme/other");
        var specification =
                call(requester, HttpMethod.GET, "/work-items/" + workItem + "/specifications", null).body().get(0);
        assertThat(specification.path("approvedBy").asString()).isEqualTo("olga");
        assertThat(specification.path("runId").isNull()).isTrue();
        assertThat(call(requester, HttpMethod.GET, "/campaigns/" + id, null).status()).isEqualTo(403);
    }
}
