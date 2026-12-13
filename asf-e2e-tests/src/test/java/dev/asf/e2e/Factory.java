package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Every process of the factory, run from its jar, with PostgreSQL and a repository named "demo". The model
 * is whatever answers at the URL given here.
 */
final class Factory implements AutoCloseable {

    /** In the order in which they start. All but the worker listen on a port. */
    enum Service {
        CONTROL_PLANE("asf-control-plane-runtime"),
        LLM_GATEWAY("asf-llm-gateway/asf-llm-gateway-runtime"),
        EXECUTION("asf-execution/asf-execution-runtime"),
        TOOL_GATEWAY("asf-tool-gateway/asf-tool-gateway-runtime"),
        WORKER("asf-agent-worker/asf-agent-worker-runtime");

        private final String module;

        Service(String module) {
            this.module = module;
        }
    }

    private static final Path ROOT = Path.of(System.getProperty("asf.root")).toAbsolutePath().normalize();

    private final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
    private final Map<Service, Process> processes = new EnumMap<>(Service.class);
    private final Map<Service, Integer> ports = new EnumMap<>(Service.class);
    private final Map<Service, Map<String, String>> environments = new EnumMap<>(Service.class);
    private final String cli = containerCli();
    private final String modelUrl;
    private final Path directory;
    private final RepositoryContent content;
    private final String apiKey;
    private final Map<Service, Map<String, String>> settings;

    /** Puts files into an empty directory and commits them. */
    interface RepositoryContent {
        void createIn(Path directory) throws Exception;
    }

    /** The directory takes the repository and its configuration, and is the caller's to delete. */
    Factory(String modelUrl, Path directory) {
        this(modelUrl, directory, Factory::writeReadme, "test-key", Map.of());
    }

    /**
     * With its own repository content and environment variables. Without an API key the LLM gateway uses the
     * credentials of whoever runs the test.
     */
    Factory(
            String modelUrl,
            Path directory,
            RepositoryContent content,
            String apiKey,
            Map<Service, Map<String, String>> settings) {
        this.modelUrl = modelUrl;
        this.directory = directory;
        this.content = content;
        this.apiKey = apiKey;
        this.settings = settings;
    }

    /** Starts everything and returns when every port answers. */
    void start() throws Exception {
        postgres.start();
        createRepository();
        for (var service : Service.values()) {
            if (service != Service.WORKER) {
                ports.put(service, freePort());
            }
        }
        configure();
        for (var service : Service.values()) {
            launch(service);
        }
        ports.keySet().forEach(this::awaitReady);
    }

    /** Starts a service that was killed, on the same port and with the same settings. */
    void start(Service service) throws IOException {
        if (processes.get(service).isAlive()) {
            throw new IllegalStateException(service + " is already running");
        }
        launch(service);
        if (ports.containsKey(service)) {
            awaitReady(service);
        }
    }

    /** Ends a service at once, as a crash would. */
    void kill(Service service) throws InterruptedException {
        processes.get(service).destroyForcibly().waitFor();
    }

    void restart(Service service) throws IOException, InterruptedException {
        kill(service);
        start(service);
    }

    String url(Service service) {
        return "http://localhost:" + ports.get(service);
    }

    /** The command line of Docker or Podman that the sandboxes are created with. */
    String cli() {
        return cli;
    }

    @Override
    public void close() {
        processes.values().forEach(Process::destroyForcibly);
        postgres.stop();
    }

    private void configure() {
        var agents = ROOT.resolve("config/agents").toString();
        environments.put(Service.CONTROL_PLANE, Map.of(
                "SERVER_PORT", "" + ports.get(Service.CONTROL_PLANE),
                "ASF_DB_URL", postgres.getJdbcUrl(),
                "ASF_DB_USER", postgres.getUsername(),
                "ASF_DB_PASSWORD", postgres.getPassword(),
                "ASF_EXECUTION_URL", url(Service.EXECUTION),
                "ASF_RUN_LEASE", "3s"));
        var gateway = new HashMap<>(Map.of(
                "ASF_LLM_GATEWAY_PORT", "" + ports.get(Service.LLM_GATEWAY),
                "ANTHROPIC_BASE_URL", modelUrl));
        if (apiKey != null) {
            gateway.put("ANTHROPIC_API_KEY", apiKey);
        }
        environments.put(Service.LLM_GATEWAY, gateway);
        environments.put(Service.EXECUTION, Map.of(
                "ASF_EXECUTION_PORT", "" + ports.get(Service.EXECUTION),
                "ASF_CONTAINER_CLI", cli,
                "ASF_SANDBOX_MEMORY", "512m",
                "ASF_REPOSITORIES_FILE", directory.resolve("repositories.yaml").toString()));
        environments.put(Service.TOOL_GATEWAY, Map.of(
                "ASF_TOOL_GATEWAY_PORT", "" + ports.get(Service.TOOL_GATEWAY),
                "ASF_CONTROL_PLANE_URL", url(Service.CONTROL_PLANE),
                "ASF_EXECUTION_URL", url(Service.EXECUTION),
                "ASF_AGENTS_DIR", agents));
        environments.put(Service.WORKER, Map.of(
                "ASF_TOOL_GATEWAY_URL", url(Service.TOOL_GATEWAY),
                "ASF_CONTROL_PLANE_URL", url(Service.CONTROL_PLANE),
                "ASF_LLM_GATEWAY_URL", url(Service.LLM_GATEWAY),
                "ASF_AGENTS_DIR", agents,
                "ASF_WORKER_POLL_INTERVAL", "100ms"));
        settings.forEach((service, extra) -> {
            var environment = new HashMap<>(environments.get(service));
            environment.putAll(extra);
            environments.put(service, environment);
        });
    }

    private void createRepository() throws Exception {
        var repository = Files.createDirectory(directory.resolve("demo"));
        content.createIn(repository);
        Files.writeString(directory.resolve("repositories.yaml"), """
                asf.sandbox.repositories.demo.url: %s
                """.formatted(repository));
    }

    private static void writeReadme(Path repository) throws Exception {
        Files.writeString(repository.resolve("README.md"), "A demo\n");
        for (var command : List.of(
                List.of("git", "init", "-q"),
                List.of("git", "add", "."),
                List.of("git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "first"))) {
            assertThat(new ProcessBuilder(command).directory(repository.toFile()).start().waitFor()).isZero();
        }
    }

    private void launch(Service service) throws IOException {
        var name = Path.of(service.module).getFileName().toString();
        var jar = ROOT.resolve(service.module)
                .resolve("target/%s-%s.jar".formatted(name, System.getProperty("asf.version")));
        var log = new File("target/%s.log".formatted(name));
        var builder = new ProcessBuilder(
                        Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-jar", jar.toString())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(log));
        builder.environment().putAll(environments.get(service));
        processes.put(service, builder.start());
    }

    private void awaitReady(Service service) {
        await().atMost(Duration.ofSeconds(60))
                .ignoreExceptionsInstanceOf(ResourceAccessException.class)
                .until(() -> RestClient.create(url(service))
                        .get()
                        .uri("/")
                        .exchange((_, _) -> true));
    }

    /** ASF_CONTAINER_CLI if set, so that a build cannot silently test another tool than the one it means. */
    static String containerCli() {
        var forced = System.getenv("ASF_CONTAINER_CLI");
        if (forced == null || forced.isBlank()) {
            return installed("docker") ? "docker" : "podman";
        }
        if (!installed(forced)) {
            throw new IllegalStateException("ASF_CONTAINER_CLI names '" + forced + "', which is not installed");
        }
        return forced;
    }

    private static boolean installed(String program) {
        return Stream.of(System.getenv("PATH").split(":"))
                .anyMatch(directory -> Files.isExecutable(Path.of(directory).resolve(program)));
    }

    private static int freePort() throws IOException {
        try (var socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
