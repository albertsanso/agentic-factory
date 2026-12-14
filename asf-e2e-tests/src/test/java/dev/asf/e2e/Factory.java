package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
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

    /** One process: all services have one, the worker can have more, numbered from 0. */
    private record Instance(Service service, int number) {}

    private static final Path ROOT = Path.of(System.getProperty("asf.root")).toAbsolutePath().normalize();

    private final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
    private final Map<Instance, Process> processes = new HashMap<>();
    private final Map<Service, Integer> ports = new EnumMap<>(Service.class);
    private final Map<Service, Map<String, String>> environments = new EnumMap<>(Service.class);
    private final String cli = containerCli();
    private final String modelUrl;
    private final Path directory;
    private final RepositoryContent content;
    private final String apiKey;
    private final Map<Service, Map<String, String>> settings;
    private int workers = 1;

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

    /** Runs this many agent workers; to be set before {@link #start()}. */
    Factory workers(int count) {
        workers = count;
        return this;
    }

    /** Starts everything and returns when every port answers. */
    void start() throws Exception {
        postgres.start();
        createRepository();
        choosePorts();
        configure();
        for (var service : Service.values()) {
            for (int number = 0; number < (service == Service.WORKER ? workers : 1); number++) {
                launch(new Instance(service, number));
            }
        }
        ports.keySet().forEach(this::awaitReady);
    }

    /** Starts a service that was killed, on the same port and with the same settings. */
    void start(Service service) throws IOException {
        start(service, 0);
    }

    void start(Service service, int number) throws IOException {
        var instance = new Instance(service, number);
        if (processes.get(instance).isAlive()) {
            throw new IllegalStateException(instance + " is already running");
        }
        launch(instance);
        if (ports.containsKey(service)) {
            awaitReady(service);
        }
    }

    /** Ends a service at once, as a crash would. */
    void kill(Service service) throws InterruptedException {
        kill(service, 0);
    }

    void kill(Service service, int number) throws InterruptedException {
        processes.get(new Instance(service, number)).destroyForcibly().waitFor();
    }

    /** Stops a process where it is, as a long pause or a lost network would, until {@link #resume}. */
    void freeze(Service service, int number) throws IOException, InterruptedException {
        signal("-STOP", service, number);
    }

    void resume(Service service, int number) throws IOException, InterruptedException {
        signal("-CONT", service, number);
    }

    private void signal(String signal, Service service, int number) throws IOException, InterruptedException {
        var pid = "" + processes.get(new Instance(service, number)).pid();
        assertThat(new ProcessBuilder("kill", signal, pid).inheritIO().start().waitFor()).isZero();
    }

    void restart(Service service) throws IOException, InterruptedException {
        kill(service);
        start(service);
    }

    String url(Service service) {
        return "http://localhost:" + ports.get(service);
    }

    /** The database of the control plane, for checks that its API cannot answer. */
    Connection database() throws SQLException {
        return DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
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
        environments.put(Service.CONTROL_PLANE, Map.ofEntries(
                Map.entry("SERVER_PORT", "" + ports.get(Service.CONTROL_PLANE)),
                Map.entry("ASF_DB_URL", postgres.getJdbcUrl()),
                Map.entry("ASF_DB_USER", postgres.getUsername()),
                Map.entry("ASF_DB_PASSWORD", postgres.getPassword()),
                Map.entry("ASF_EXECUTION_URL", url(Service.EXECUTION)),
                Map.entry("ASF_WORKFLOWS_DIR", ROOT.resolve("config/workflows").toString()),
                Map.entry("ASF_WORKFLOW", "simple"),
                Map.entry("ASF_AGENTS_DIR", agents),
                Map.entry("ASF_RUN_LEASE", "3s"),
                // Set here, so that no variable of the machine counts. Above what any test spends, also the $2 of
                // the smoke test.
                Map.entry("ASF_WORK_ITEM_BUDGET_USD", "30"),
                Map.entry("ASF_RUN_BUDGET_USD", "5")));
        var gateway = new HashMap<>(Map.of(
                "ASF_LLM_GATEWAY_PORT", "" + ports.get(Service.LLM_GATEWAY),
                "ASF_CONTROL_PLANE_URL", url(Service.CONTROL_PLANE),
                "ASF_MODEL_PRICES_FILE", ROOT.resolve("config/model-prices.yaml").toString(),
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

    static void writeReadme(Path repository) throws Exception {
        Files.writeString(repository.resolve("README.md"), "A demo\n");
        for (var command : List.of(
                List.of("git", "init", "-q"),
                List.of("git", "add", "."),
                List.of("git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "first"))) {
            assertThat(new ProcessBuilder(command).directory(repository.toFile()).start().waitFor()).isZero();
        }
    }

    private void launch(Instance instance) throws IOException {
        var service = instance.service();
        var name = Path.of(service.module).getFileName().toString();
        var jar = ROOT.resolve(service.module)
                .resolve("target/%s-%s.jar".formatted(name, System.getProperty("asf.version")));
        var suffix = instance.number() == 0 ? "" : "-" + (instance.number() + 1);
        var log = new File("target/%s%s.log".formatted(name, suffix));
        var builder = new ProcessBuilder(
                        Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-jar", jar.toString())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(log));
        builder.environment().putAll(environments.get(service));
        processes.put(instance, builder.start());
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

    /** A free port for each service that listens. All are held open together, so that no two get the same. */
    private void choosePorts() throws IOException {
        var sockets = new ArrayList<ServerSocket>();
        try {
            for (var service : Service.values()) {
                if (service != Service.WORKER) {
                    var socket = new ServerSocket(0);
                    sockets.add(socket);
                    ports.put(service, socket.getLocalPort());
                }
            }
        } finally {
            for (var socket : sockets) {
                socket.close();
            }
        }
    }
}
