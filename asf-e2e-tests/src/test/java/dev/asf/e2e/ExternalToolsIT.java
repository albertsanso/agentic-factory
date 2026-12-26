package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import dev.asf.toolgateway.adapter.mcp.FakeMcpServer;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * A tool of an external server, from its configuration to its use: seen, approved, called, changed while an agent
 * works, and approved again. The server is a fake one on this machine.
 */
class ExternalToolsIT {

    /** Invented, and assembled here, so that no scanner reports this repository. */
    private static final String INVENTED_KEY = "AKIA" + "IOSFODNN7EXAMPLQ";

    private static final String CREDENTIAL = "handbook-credential-7f3a9c2e5b1d";
    private static final String TOOL = "docs__search";

    private static FakeClaude claude;
    private static FakeMcpServer docs;
    private static Factory factory;
    private static RestClient http;

    @TempDir
    static Path directory;

    @BeforeAll
    static void startFactory() throws Exception {
        claude = new FakeClaude();
        docs = new FakeMcpServer();
        docs.pages.add(List.of(FakeMcpServer.tool("search", "Searches the handbook")));
        // The server repeats what it was sent.
        docs.result = "{\"content\": [{\"type\": \"text\", \"text\": \"Nothing found for " + CREDENTIAL + "\"}]}";
        var servers = Files.writeString(directory.resolve("tool-servers.yaml"), """
                asf:
                  tool-servers:
                    docs:
                      url: %s
                      credential: bearer
                      repositories: [demo]
                      tools: [search]
                """.formatted(docs.url()));
        var credentials = Files.createDirectory(directory.resolve("tool-credentials"));
        Files.writeString(credentials.resolve("docs"), CREDENTIAL + "\n");
        factory = new Factory(claude.url(), directory, ExternalToolsIT::repository, "test-key", Map.of(
                Service.CONTROL_PLANE, Map.of(
                        "ASF_TOOL_SERVERS_FILE", servers.toString(),
                        "ASF_AGENTS_DIR", agentsWithTheTool().toString()),
                Service.TOOL_GATEWAY, Map.of(
                        "ASF_TOOL_SERVERS_FILE", servers.toString(),
                        "ASF_TOOL_CREDENTIALS_DIR", credentials.toString(),
                        "ASF_TOOL_OBSERVATION_INTERVAL", "1s")));
        factory.start();
        http = factory.api();
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        if (docs != null) {
            docs.close();
        }
        claude.close();
    }

    @Test
    void anApprovedToolIsUsedAndWithheldOnceItsServerChangesIt() throws Exception {
        await().atMost(Duration.ofSeconds(60)).until(() -> tool().path("state").asString("").equals("WAITING"));
        assertThat(tool().path("present").path("definition").path("description").asString())
                .isEqualTo("Searches the handbook");
        approve("It searches the handbook only");
        var held = new CompletableFuture<Void>();
        claude.gate = request -> request.path("messages").toString().contains(FakeClaude.EXTERNAL_INTENT)
                        && request.path("messages").valueStream()
                                        .filter(message -> message.path("role").asString().equals("assistant"))
                                        .count()
                                == 2
                ? held
                : CompletableFuture.completedFuture(null);

        var item = http.post()
                .uri("/intents")
                .body(Map.of("repository", "demo", "text", FakeClaude.EXTERNAL_INTENT))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
        await().atMost(Duration.ofSeconds(90)).until(() -> callsOfTheCoder(2).isPresent());
        assertNoCredentialInTheSandboxes();

        // The server changes its tool while the agent works with it.
        docs.pages.set(0, List.of(FakeMcpServer.tool("search", "Searches everything")));
        await().atMost(Duration.ofSeconds(60)).until(() -> tool().path("state").asString().equals("CHANGED"));
        held.complete(null);

        await().atMost(Duration.ofSeconds(120)).until(() -> {
            factory.approve(item);
            return http.get().uri("/work-items/{id}", item).retrieve().body(JsonNode.class)
                    .path("status").asString().equals("DONE");
        });

        // One call reached the server, with a placeholder in place of the key.
        var sent = docs.requests.stream().filter(request -> request.body().contains("tools/call")).toList();
        assertThat(sent).singleElement().satisfies(request -> assertThat(request.body())
                .contains("AWS_ACCESS_KEY_ID=[redacted:aws-access-key:")
                .doesNotContain(INVENTED_KEY));
        var last = callsOfTheCoder(3).orElseThrow().path("messages").toString();
        assertThat(last)
                .contains("Nothing found for [credential]")
                .contains("is withheld")
                .contains("<tool-output-")
                .doesNotContain(CREDENTIAL, INVENTED_KEY);

        // The person approves the change, and the tool is offered again.
        approve("Read what it says now");
        assertThat(tool().path("state").asString()).isEqualTo("OFFERED");
        assertThat(tool().path("approved").path("definition").path("description").asString())
                .isEqualTo("Searches everything");

        var run = http.get().uri("/work-items/{id}/usage", item).retrieve().body(JsonNode.class)
                .path("runs").path(0).path("runId").asString();
        assertThat(http.get().uri("/runs/{id}/transcript", run).retrieve().body(String.class))
                .contains(TOOL)
                .doesNotContain(CREDENTIAL, INVENTED_KEY);
        assertNoCredentialInTheDatabase();
        try (var logs = Files.newDirectoryStream(Path.of("target"), "asf-*.log")) {
            for (var log : logs) {
                assertThat(new String(Files.readAllBytes(log), StandardCharsets.UTF_8))
                        .as(log.toString())
                        .doesNotContain(CREDENTIAL);
            }
        }
    }

    private static JsonNode tool() {
        var listed = http.get().uri("/external-tools").retrieve().body(JsonNode.class);
        return listed.path("servers").path(0).path("tools").path(0);
    }

    private static void approve(String reason) {
        factory.client(Service.CONTROL_PLANE)
                .build()
                .post()
                .uri("/external-tools/{name}/approvals", TOOL)
                .header("Authorization", "Bearer " + factory.leadToken())
                .body(Map.of(
                        "digest", tool().path("present").path("definition").path("digest").asString(),
                        "readOnly", true,
                        "reason", reason))
                .retrieve()
                .toBodilessEntity();
    }

    /** The call of the Coder that has this many answers of the model behind it. */
    private static java.util.Optional<JsonNode> callsOfTheCoder(long answers) {
        return claude.requests.stream()
                .filter(request -> request.path("system").asString().contains("You are the Coder agent"))
                .filter(request -> request.path("messages").toString().contains(FakeClaude.EXTERNAL_INTENT))
                .filter(request -> request.path("messages").valueStream()
                                .filter(message -> message.path("role").asString().equals("assistant"))
                                .count()
                        == answers)
                .findFirst();
    }

    private static void assertNoCredentialInTheSandboxes() throws Exception {
        var sandboxes = factory.sandboxes();
        assertThat(sandboxes).isNotEmpty();
        for (var sandbox : sandboxes) {
            var process = new ProcessBuilder(factory.cli(), "exec", sandbox, "sh", "-c",
                    "env; grep -rsF " + CREDENTIAL + " /workspace /tmp /run /etc /home /root; true")
                    .redirectErrorStream(true)
                    .start();
            assertThat(new String(process.getInputStream().readAllBytes())).doesNotContain(CREDENTIAL);
        }
    }

    /** Every row of every table of the factory, as text; bytes show as hex. */
    private static void assertNoCredentialInTheDatabase() throws Exception {
        var hex = HexFormat.of().formatHex(CREDENTIAL.getBytes(StandardCharsets.UTF_8));
        try (var connection = factory.database();
                var statement = connection.createStatement()) {
            var tables = new ArrayList<String>();
            try (var rows = statement.executeQuery("""
                    select table_schema || '.' || table_name from information_schema.tables
                    where table_type = 'BASE TABLE' and table_schema not in ('pg_catalog', 'information_schema')""")) {
                while (rows.next()) {
                    tables.add(rows.getString(1));
                }
            }
            assertThat(tables).hasSizeGreaterThan(20);
            for (var table : tables) {
                try (var rows = statement.executeQuery("select count(*) from " + table + " as row where row::text like '%"
                        + CREDENTIAL + "%' or row::text like '%" + hex + "%'")) {
                    rows.next();
                    assertThat(rows.getLong(1)).as(table).isZero();
                }
            }
        }
    }

    private static void repository(Path repository) throws Exception {
        Files.writeString(repository.resolve(FakeClaude.SECRETS_FILE), "AWS_ACCESS_KEY_ID=" + INVENTED_KEY + "\n");
        Factory.writeReadme(repository);
    }

    /** The shipped agents, and a version of the Coder that has the tool too. */
    private static Path agentsWithTheTool() throws IOException {
        var shipped = Path.of(System.getProperty("asf.root")).resolve("config/agents").toAbsolutePath().normalize();
        var agents = directory.resolve("agents");
        try (var files = Files.walk(shipped)) {
            for (var file : files.toList()) {
                var copy = agents.resolve(shipped.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(copy);
                } else {
                    Files.copy(file, copy);
                }
            }
        }
        var next = Files.createDirectories(agents.resolve("coder/1.3.0"));
        Files.copy(shipped.resolve("coder/1.2.0/prompt.md"), next.resolve("prompt.md"));
        var settings = Files.readString(shipped.resolve("coder/1.2.0/agent.yaml"));
        var changed = settings.replace("  - run_command\n", "  - run_command\n  - " + TOOL + "\n");
        assertThat(changed).isNotEqualTo(settings);
        Files.writeString(next.resolve("agent.yaml"), changed);
        return agents;
    }
}
