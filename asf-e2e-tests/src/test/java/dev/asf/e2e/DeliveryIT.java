package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/** Runs every process of the factory, with real sandboxes on a real repository. Only Claude is fake. */
class DeliveryIT {

    private static final Path ROOT = Path.of(System.getProperty("asf.root")).toAbsolutePath().normalize();
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
    private static final List<Process> PROCESSES = new ArrayList<>();

    private static FakeClaude claude;
    private static final String CLI = Stream.of(System.getenv("PATH").split(":"))
                    .anyMatch(directory -> Files.isExecutable(Path.of(directory, "docker")))
            ? "docker"
            : "podman";

    @TempDir
    static Path repositories;

    private static String toolGatewayUrl;
    private static RestClient http;
    private static Map<String, String> workerEnvironment;
    private static Process worker;

    @BeforeAll
    static void startFactory() throws Exception {
        POSTGRES.start();
        claude = new FakeClaude();
        int controlPlane = freePort();
        int gateway = freePort();
        int toolGateway = freePort();
        int execution = freePort();
        createRepository();
        start("asf-control-plane-runtime", Map.of(
                "SERVER_PORT", "" + controlPlane,
                "ASF_DB_URL", POSTGRES.getJdbcUrl(),
                "ASF_DB_USER", POSTGRES.getUsername(),
                "ASF_DB_PASSWORD", POSTGRES.getPassword(),
                "ASF_EXECUTION_URL", "http://localhost:" + execution,
                "ASF_RUN_LEASE", "3s"));
        start("asf-llm-gateway/asf-llm-gateway-runtime", Map.of(
                "ASF_LLM_GATEWAY_PORT", "" + gateway,
                "ANTHROPIC_BASE_URL", claude.url(),
                "ANTHROPIC_API_KEY", "test-key"));
        start("asf-execution/asf-execution-runtime", Map.of(
                "ASF_EXECUTION_PORT", "" + execution,
                "ASF_CONTAINER_CLI", CLI,
                "ASF_SANDBOX_MEMORY", "512m",
                "ASF_REPOSITORIES_FILE", repositories.resolve("repositories.yaml").toString()));
        start("asf-tool-gateway/asf-tool-gateway-runtime", Map.of(
                "ASF_TOOL_GATEWAY_PORT", "" + toolGateway,
                "ASF_CONTROL_PLANE_URL", "http://localhost:" + controlPlane,
                "ASF_EXECUTION_URL", "http://localhost:" + execution,
                "ASF_AGENTS_DIR", ROOT.resolve("config/agents").toString()));
        toolGatewayUrl = "http://localhost:" + toolGateway;
        workerEnvironment = Map.of(
                "ASF_TOOL_GATEWAY_URL", toolGatewayUrl,
                "ASF_CONTROL_PLANE_URL", "http://localhost:" + controlPlane,
                "ASF_LLM_GATEWAY_URL", "http://localhost:" + gateway,
                "ASF_AGENTS_DIR", ROOT.resolve("config/agents").toString(),
                "ASF_WORKER_POLL_INTERVAL", "100ms");
        worker = startWorker();
        http = RestClient.create("http://localhost:" + controlPlane);
        for (int port : List.of(controlPlane, gateway, toolGateway, execution)) {
            await().atMost(Duration.ofSeconds(60))
                    .ignoreExceptionsInstanceOf(ResourceAccessException.class)
                    .until(() -> RestClient.create("http://localhost:" + port)
                            .get()
                            .uri("/")
                            .exchange((_, _) -> true));
        }
    }

    @AfterAll
    static void stopFactory() {
        PROCESSES.forEach(Process::destroyForcibly);
        claude.close();
        POSTGRES.stop();
    }

    @Test
    void agentsDeliverAnIntent() {
        var item = submit("Add a health endpoint");

        awaitStatus(item, "DONE", 60);

        var calls = callsFor("Add a health endpoint");
        assertThat(calls).hasSize(6);
        var first = calls.getFirst();
        assertThat(first.path("system").asString()).contains("You are the Coder agent");
        assertThat(first.path("output_config").path("format").path("type").asString()).isEqualTo("json_schema");
        assertThat(first.path("tools").valueStream().map(t -> t.path("name").asString()))
                .containsExactlyInAnyOrder("read_file", "write_file", "edit_file", "run_command");

        var conversation = calls.get(3).path("messages");
        assertThat(conversation.size()).isEqualTo(7);
        assertThat(conversation.path(1).path("content").path(0).path("signature").asString())
                .isEqualTo(FakeClaude.SIGNATURE);
        assertThat(conversation.path(2).toString()).contains("Done").contains("\"is_error\":false");
        assertThat(conversation.path(4).toString()).contains("old_text was not found").contains("\"is_error\":true");
        assertThat(conversation.path(6).toString()).contains("Exit code 0").contains("hello from 0").contains("A demo");

        // The Tester starts from a fresh sandbox that has the Coder's file.
        var tester = calls.getLast();
        assertThat(tester.path("system").asString()).contains("You are the Tester agent");
        assertThat(tester.path("messages").path(0).toString()).contains("report of the coder");
        assertThat(tester.path("messages").path(2).toString()).contains("hello from 0");

        var patch = http.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
        assertThat(patch).contains("+++ b/greet.sh").contains("+echo 'hello from 0'");
    }

    @Test
    void theToolGatewayRefusesCallersWithoutARun() {
        var status = RestClient.create(toolGatewayUrl)
                .post()
                .uri("/mcp")
                .header("Authorization", "Bearer guess")
                .body(Map.of("jsonrpc", "2.0", "id", 1, "method", "tools/list"))
                .exchange((_, response) -> response.getStatusCode().value());

        assertThat(status).isEqualTo(401);
    }

    @Test
    void invalidToolCallsAreFeedbackForTheAgent() {
        var item = submit("A clumsy agent");
        awaitStatus(item, "DONE", 60);

        var calls = callsFor("A clumsy agent");
        assertThat(calls).hasSize(6);
        var messages = calls.get(2).path("messages");
        assertThat(messages.path(2).toString()).contains("\"is_error\":true").contains("new_text");
        assertThat(messages.path(4).toString()).contains("\"is_error\":true").contains("deploy");
    }

    @Test
    void anUnknownRepositoryIsReportedToTheAgent() {
        submit("Work on nothing", "missing");

        await().atMost(Duration.ofSeconds(30))
                .until(() -> callsFor("Work on nothing").stream()
                        .anyMatch(r -> r.toString().contains("Repository 'missing' is not configured")));
    }

    @Test
    void aBlockedAgentBlocksTheWorkItem() {
        var item = submit("This is too vague");

        assertThat(awaitStatus(item, "BLOCKED", 30).path("blockedReason").asString())
                .isEqualTo("Stage 'implement' failed: Which service?");
    }

    @Test
    void anotherWorkerTakesOverWhenOneIsKilled() throws Exception {
        var before = sandboxes();
        claude.slow = true;
        var item = submit("Survive a killed worker");
        await().atMost(Duration.ofSeconds(20)).until(() -> callsFor("Survive a killed worker").size() == 2);
        assertThat(sandboxes()).hasSize(before.size() + 1);

        worker.destroyForcibly().waitFor();
        claude.slow = false;
        worker = startWorker();

        awaitStatus(item, "DONE", 60);
        assertThat(callsFor("Survive a killed worker")).hasSize(8);
        assertThat(sandboxes()).isEqualTo(before);
    }

    @Test
    void aLostSandboxStartsANewAttempt() throws Exception {
        var before = sandboxes();
        claude.slow = true;
        var item = submit("Survive a lost sandbox");
        await().atMost(Duration.ofSeconds(20)).until(() -> callsFor("Survive a lost sandbox").size() == 2);

        var sandbox = new ArrayList<>(sandboxes());
        sandbox.removeAll(before);
        containers("rm", "--force", sandbox.getFirst());
        claude.slow = false;

        awaitStatus(item, "DONE", 60);
        assertThat(callsFor("Survive a lost sandbox")).hasSize(8);
        assertThat(sandboxes()).isEqualTo(before);
    }

    @Test
    void anOverloadedModelOnlyDelaysTheWork() {
        claude.overloaded = true;
        var item = submit("Wait for the model");
        await().atMost(Duration.ofSeconds(20)).until(() -> !callsFor("Wait for the model").isEmpty());
        claude.overloaded = false;

        awaitStatus(item, "DONE", 60);
    }

    private static List<String> sandboxes() throws Exception {
        return containers("ps", "--filter", "name=asf-", "--format", "{{.Names}}")
                .lines()
                .sorted()
                .toList();
    }

    private static String containers(String... arguments) throws Exception {
        var command = new ArrayList<>(List.of(CLI));
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).start();
        var output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).isZero();
        return output;
    }

    private static void createRepository() throws Exception {
        var repository = Files.createDirectory(repositories.resolve("demo"));
        Files.writeString(repository.resolve("README.md"), "A demo\n");
        for (var command : List.of(
                List.of("git", "init", "-q"),
                List.of("git", "add", "."),
                List.of("git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "first"))) {
            assertThat(new ProcessBuilder(command).directory(repository.toFile()).start().waitFor()).isZero();
        }
        Files.writeString(repositories.resolve("repositories.yaml"), """
                asf.sandbox.repositories.demo.url: %s
                """.formatted(repository));
    }

    private static String submit(String text) {
        return submit(text, "demo");
    }

    private static String submit(String text, String repository) {
        return http.post()
                .uri("/intents")
                .body(Map.of("requester", "e2e", "repository", repository, "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private static JsonNode awaitStatus(String id, String status, int seconds) {
        return await().atMost(Duration.ofSeconds(seconds))
                .until(
                        () -> http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class),
                        item -> item.path("status").asString().equals(status));
    }

    private static List<JsonNode> callsFor(String text) {
        return claude.requests.stream()
                .filter(r -> r.path("messages").toString().contains(text))
                .toList();
    }

    private static Process startWorker() throws IOException {
        return start("asf-agent-worker/asf-agent-worker-runtime", workerEnvironment);
    }

    private static Process start(String module, Map<String, String> environment) throws IOException {
        var name = Path.of(module).getFileName().toString();
        var jar = ROOT.resolve(module)
                .resolve("target/%s-%s.jar".formatted(name, System.getProperty("asf.version")));
        var log = new File("target/%s.log".formatted(name));
        var builder = new ProcessBuilder(
                        Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-jar", jar.toString())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(log));
        builder.environment().putAll(environment);
        var process = builder.start();
        PROCESSES.add(process);
        return process;
    }

    private static int freePort() throws IOException {
        try (var socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
