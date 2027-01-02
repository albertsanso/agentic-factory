package dev.asf.e2e;

import dev.asf.channels.adapter.slack.FakeSlack;
import dev.asf.execution.adapter.docker.DockerRuntime;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.platform.security.BearerTokenInterceptor;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.security.TokenIssuer;
import java.io.IOException;
import java.net.BindException;
import java.net.ServerSocket;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.awaitility.Awaitility;
import org.awaitility.core.ConditionEvaluationListener;
import org.awaitility.core.EvaluatedCondition;
import org.awaitility.core.TimeoutEvent;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

/**
 * Every process of the factory, run from its jar, with PostgreSQL and repositories with the same content: "demo" and "notes",
 * which ends with a patch, and "pr", which ends with a pull request on {@link FakeGitHub}. The model is whatever
 * answers at the URL given here.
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

    /** One process: all services have one, the worker and the control plane can have more, numbered from 0. */
    private record Instance(Service service, int number) {}

    private static final String APP_ID = "4242";

    /** Above the slowest answer that a test waits for, a tool that runs in a sandbox. */
    static final Duration HTTP_TIMEOUT = Duration.ofSeconds(60);

    private static final Path ROOT = Path.of(System.getProperty("asf.root")).toAbsolutePath().normalize();

    // Longer than the default of a minute, which a machine that runs shards side by side can exceed.
    private final PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17-alpine").withStartupTimeout(Duration.ofMinutes(3));
    private final Map<Instance, Process> processes = new HashMap<>();
    private final Map<Service, Integer> ports = new EnumMap<>(Service.class);
    private int previewPort;
    private final Map<Service, Map<String, String>> environments = new EnumMap<>(Service.class);
    private final String cli = containerCli();
    private final String modelUrl;
    private final Path directory;
    private final RepositoryContent content;
    private final String apiKey;
    private final Map<Service, Map<String, String>> settings;
    /** Environment variables that a restart added for one test. */
    private final Map<Service, Map<String, String>> overrides = new EnumMap<>(Service.class);
    private int workers = 1;
    private int controlPlanes = 1;
    /** What each control plane after the first listens on: the API and the pages of previews. */
    private final Map<Integer, List<Integer>> replicaPorts = new HashMap<>();
    /** In front of the control planes, if there are several; everybody reaches them through it. */
    private IdleProxy controlPlaneProxy;
    private String collectorUrl;
    /** Where each process answers health; a port for each, so that several workers can run. */
    private final Map<Instance, Integer> managementPorts = new HashMap<>();
    private FakeGitHub github;
    /** Between the workers and the LLM gateway. */
    private IdleProxy proxy;
    private Path appKeyFile;
    private String operatorToken;
    private boolean merging;
    private String guardToken;
    private String secondOperatorToken;
    private String requesterToken;
    private boolean issues;
    private String codeOwnerToken;
    private String securityToken;
    private String leadToken;
    private String committerToken;
    private String productOwnerToken;
    private String releaseManagerToken;
    private String qaLeadToken;

    /** The member IDs that the users of {@link #slack} have in Slack. The operator of {@link #api} has none. */
    static final String REQUESTER_ACCOUNT = "U0REQUESTER";
    static final String OPERATOR_ACCOUNT = "U0OPERATOR";
    static final String CODE_OWNER_ACCOUNT = "U0CODEOWNER";
    static final String COMMITTER_ACCOUNT = "U0COMMITTER";

    private FakeSlack slack;

    /**
     * Has the control plane tell people in this Slack, with reminders about gates after a minute; to be set before
     * {@link #start()}. The caller closes it.
     */
    /** The repository "pr" also has {@code builds.watch}: its main branch is diagnosed when it breaks. */
    /**
     * The repository "pr" names the check "test", which automatic merging needs, and there is an operator with the
     * approver role security, who can let a project merge ({@link #guardToken}).
     */
    Factory automaticMerge() {
        this.merging = true;
        return this;
    }

    /** The API token of the operator with the role security; only with {@link #automaticMerge}. */
    String guardToken() {
        return guardToken;
    }

    Factory watchBuilds() {
        watching = true;
        return this;
    }

    private boolean watching;

    /**
     * Has further repositories on GitHub, each with its name and, beside the usual content, the files of its entry;
     * to be set before {@link #start()}.
     */
    Factory campaignRepositories(Map<String, Map<String, String>> repositories) {
        campaigned = repositories;
        return this;
    }

    private Map<String, Map<String, String>> campaigned = Map.of();

    /** Issues of the repository {@code pr} with the label {@code factory} start work, at most two at a time. */
    Factory issues() {
        issues = true;
        return this;
    }

    /** Adds a monitoring system and a person on call. */
    Factory incidents() {
        incidents = true;
        return this;
    }

    private boolean incidents;
    private String monitorToken;
    private String onCallToken;

    String monitorToken() {
        return monitorToken;
    }

    Factory slack(FakeSlack fake) {
        slack = fake;
        return this;
    }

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

    /** Runs this many control planes behind one address; to be set before {@link #start()}. */
    Factory controlPlanes(int count) {
        controlPlanes = count;
        return this;
    }

    /** The executor ID of a control plane, which follows from the name of its host as in a container. */
    static String executor(int number) {
        return "control-plane-" + number;
    }

    /** What a control plane logs, also in earlier tests of the same build. */
    static Path controlPlaneLog(int number) {
        return logOf(new Instance(Service.CONTROL_PLANE, number));
    }

    private int count(Service service) {
        return switch (service) {
            case WORKER -> workers;
            case CONTROL_PLANE -> controlPlanes;
            default -> 1;
        };
    }

    /** Lets every process send its traces and metrics to this collector; to be set before {@link #start()}. */
    Factory observed(String url) {
        collectorUrl = url;
        return this;
    }

    /** The port on which this process answers liveness and readiness. */
    int managementPort(Service service) {
        return managementPorts.get(new Instance(service, 0));
    }

    /**
     * Starts everything and returns when every port answers. From then on until {@link #close()}, every wait of
     * Awaitility that times out, the test's own included, first has every process write its threads to its log.
     */
    void start() throws Exception {
        Awaitility.setDefaultConditionEvaluationListener(new ConditionEvaluationListener<>() {
            @Override
            public void conditionEvaluated(EvaluatedCondition<Object> condition) {}

            @Override
            public void onTimeout(TimeoutEvent timeout) {
                dumpThreads();
            }
        });
        postgres.start();
        createRepository();
        createIdentities();
        choosePorts();
        buildScannerStub();
        configure();
        for (var service : Service.values()) {
            for (int number = 0; number < count(service); number++) {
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

    /** Asks a process to end, as a stop of its container does (SIGTERM); returns without waiting for it. */
    void terminate(Service service, int number) throws IOException, InterruptedException {
        signal("-TERM", service, number);
    }

    boolean isAlive(Service service, int number) {
        return processes.get(new Instance(service, number)).isAlive();
    }

    /** Whether the process ended within this time. */
    boolean awaitExit(Service service, int number, Duration limit) throws InterruptedException {
        return processes.get(new Instance(service, number)).waitFor(limit.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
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

    /**
     * Has every running process write the stack of each of its threads to its log, as a JVM does on SIGQUIT, to show
     * where a process that does not answer is stuck. A frozen process writes it when it is resumed.
     */
    void dumpThreads() {
        processes.forEach((instance, process) -> {
            if (process.isAlive()) {
                try {
                    new ProcessBuilder("kill", "-QUIT", "" + process.pid()).inheritIO().start().waitFor();
                } catch (IOException e) {
                    System.err.println("Could not dump the threads of " + instance + ": " + e);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
    }

    /** The process ID of each running process, by its name. */
    Map<String, Long> pids() {
        var pids = new HashMap<String, Long>();
        processes.forEach((instance, process) -> {
            if (process.isAlive()) {
                var name = instance.service().name().toLowerCase(Locale.ROOT).replace('_', '-');
                pids.put(instance.number() == 0 ? name : name + "-" + instance.number(), process.pid());
            }
        });
        return pids;
    }

    void restart(Service service) throws IOException, InterruptedException {
        kill(service);
        start(service);
    }

    /** Restarts with these further environment variables; an empty map takes those of an earlier call away. */
    void restart(Service service, Map<String, String> variables) throws IOException, InterruptedException {
        overrides.put(service, variables);
        restart(service);
    }

    String url(Service service) {
        if (service == Service.CONTROL_PLANE && controlPlaneProxy != null) {
            return controlPlaneProxy.url();
        }
        return "http://localhost:" + ports.get(service);
    }

    /**
     * A client of this process that gives up on an answer after {@link #HTTP_TIMEOUT}, and first has every process
     * write its threads to its log. A process that froze answers nothing, and without a limit the test would wait
     * until the build's own.
     */
    RestClient.Builder client(Service service) {
        var requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        requests.setReadTimeout(HTTP_TIMEOUT);
        return RestClient.builder()
                .baseUrl(url(service))
                .requestFactory(requests)
                .requestInterceptor((request, body, execution) -> {
                    try {
                        return execution.execute(request, body);
                    } catch (HttpTimeoutException e) {
                        dumpThreads();
                        throw e;
                    }
                });
    }

    /** The private key of a service that calls others. */
    Path keyFile(Service service) {
        return directory.resolve(".asf/keys/" + identity(service).id() + ".key");
    }

    /** Sends the identity of one service to another, for a test that calls in its place. */
    BearerTokenInterceptor as(Service caller, Service receiver) {
        var issuer = TokenIssuer.read(identity(caller), keyFile(caller), Clock.systemUTC());
        return new BearerTokenInterceptor(issuer, identity(receiver), Clock.systemUTC());
    }

    /** The API token of a user with the role of operator. */
    String operatorToken() {
        return operatorToken;
    }

    /** The API token of a second operator, for what one alone may not decide. */
    String secondOperatorToken() {
        return secondOperatorToken;
    }

    String requesterToken() {
        return requesterToken;
    }

    /** The API token of an approver who wrote to the pull requests of the tests, as {@code committer-gh}. */
    String committerToken() {
        return committerToken;
    }

    /** The API token of a second user with the approver role {@code security}. */
    String leadToken() {
        return leadToken;
    }

    /** The API token of the approver with this role. */
    String approverToken(String role) {
        return switch (role) {
            case "code-owner" -> codeOwnerToken;
            case "on-call" -> onCallToken;
            case "security" -> securityToken;
            case "product-owner" -> productOwnerToken;
            case "release-manager" -> releaseManagerToken;
            case "qa-lead" -> qaLeadToken;
            // Whoever calls api() submitted the work, and decides about its specification.
            case "requester" -> operatorToken;
            default -> throw new IllegalArgumentException("No approver with the role " + role);
        };
    }

    /**
     * Approves the open gate of the work item for every role that it misses, each through its approver. Returns
     * whether there was one.
     */
    boolean approve(String workItemId) {
        var gates = api().get().uri("/work-items/{id}/gates", workItemId).retrieve().body(JsonNode.class);
        for (var gate : gates) {
            if (gate.path("status").asString().equals("OPEN")) {
                for (var role : gate.path("missingRoles")) {
                    decide(gate, role.asString(), "approve", null);
                }
                return true;
            }
        }
        return false;
    }

    /** {@code decision} is {@code approve}, or {@code request-changes} with a comment. */
    void decide(JsonNode gate, String role, String decision, String comment) {
        var body = new HashMap<String, String>();
        body.put("role", role);
        body.put("change", gate.path("change").asString());
        body.put("comment", comment);
        client(Service.CONTROL_PLANE)
                .build()
                .post()
                .uri("/gates/{id}/{decision}", gate.path("id").asString(), decision)
                .header("Authorization", "Bearer " + approverToken(role))
                .body(body)
                .retrieve()
                .toBodilessEntity();
    }

    /** The public API of the control plane, called by an operator. */
    RestClient api() {
        return client(Service.CONTROL_PLANE)
                .defaultHeaders(headers -> headers.setBearerAuth(operatorToken))
                .build();
    }

    private static ServiceName identity(Service service) {
        return switch (service) {
            case CONTROL_PLANE -> ServiceName.CONTROL_PLANE;
            case LLM_GATEWAY -> ServiceName.LLM_GATEWAY;
            case EXECUTION -> ServiceName.EXECUTION;
            case TOOL_GATEWAY -> ServiceName.TOOL_GATEWAY;
            case WORKER -> ServiceName.AGENT_WORKER;
        };
    }

    /** The GitHub of this factory, which holds the repository "pr" as {@code acme/pr}. */
    /** The port of the pages of previews. */
    int previewPort() {
        return previewPort;
    }

    FakeGitHub github() {
        return github;
    }

    /** The private key of the GitHub App, as the control plane reads it. */
    Path appKeyFile() {
        return appKeyFile;
    }

    /** The directory of the factory: its repositories, keys and configuration. */
    Path directory() {
        return directory;
    }

    /** The database of the control plane, for checks that its API cannot answer. */
    Connection database() throws SQLException {
        return DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }

    /**
     * The names of this factory's containers: the sandboxes of its runs, previews and checks, and their proxies and
     * doors, sorted. Other tests use the same container tool at the same time, so a test counts and removes only these. {@code options} go to
     * {@code ps}.
     */
    List<String> sandboxes(String... options) throws Exception {
        var command = new ArrayList<>(List.of(cli, "ps", "--filter", "name=asf-", "--format", "{{.Names}}"));
        command.addAll(List.of(options));
        var cluster = environments.get(Service.EXECUTION);
        if ("kubernetes".equals(cluster.get("ASF_SANDBOX_PLATFORM"))) {
            // The pods, which the options of the container tool do not apply to.
            command = new ArrayList<>(List.of(
                    "kubectl", "--kubeconfig=" + cluster.get("ASF_SANDBOX_KUBECONFIG"), "get", "pods",
                    "--output=jsonpath={range .items[*]}{.metadata.name}{\"\\n\"}{end}"));
        }
        var process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        var names = new String(process.getInputStream().readAllBytes()).lines().sorted().toList();
        assertThat(process.waitFor()).isZero();
        var runs = new ArrayList<String>();
        try (var connection = database();
                var statement = connection.createStatement();
                var rows = statement.executeQuery("""
                        select id::text from agent_execution.run
                        union select id::text from agent_execution.task_merge""")) {
            while (rows.next()) {
                runs.add("asf-" + rows.getString(1) + "-");
            }
        }
        runs.addAll(derived("preview.generation", "select preview_id::text, number::text from preview.generation"));
        runs.addAll(derived("quality.verification", """
                select v.id::text, what from quality.verification v
                cross join unnest(array['scan', 'coverage/base', 'coverage/change', 'end-to-end/base',
                        'end-to-end/change']) what"""));
        return names.stream().filter(name -> runs.stream().anyMatch(name::startsWith)).toList();
    }

    /**
     * The starts of the names of the sandboxes whose IDs follow from two values, as those of previews
     * ({@code Generation.sandboxOf}) and of checks ({@code CheckSandboxes}) do. None while the table is not there, as
     * with an earlier release.
     */
    private List<String> derived(String table, String query) throws Exception {
        var names = new ArrayList<String>();
        try (var connection = database(); var statement = connection.createStatement()) {
            try (var found = statement.executeQuery("select to_regclass('" + table + "') is not null")) {
                found.next();
                if (!found.getBoolean(1)) {
                    return names;
                }
            }
            try (var rows = statement.executeQuery(query)) {
                while (rows.next()) {
                    var id = java.util.UUID.nameUUIDFromBytes(
                            (rows.getString(1) + "/" + rows.getString(2)).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    names.add("asf-" + id + "-");
                }
            }
        }
        return names;
    }

    /** The command line of Docker or Podman that the sandboxes are created with. */
    String cli() {
        return cli;
    }

    @Override
    public void close() {
        Awaitility.setDefaultConditionEvaluationListener(null);
        processes.values().forEach(Process::destroyForcibly);
        postgres.stop();
        if (github != null) {
            github.close();
        }
        for (var open : new IdleProxy[] {proxy, controlPlaneProxy}) {
            if (open != null) {
                try {
                    open.close();
                } catch (IOException e) {
                    System.err.println("Could not close the proxy: " + e);
                }
            }
        }
    }

    private static final String SCANNER_IMAGE = "localhost/asf-test/scanner-stub:e2e";

    /**
     * An image that writes the document of the scanners without their tools: it reports each line of the change that
     * holds {@link FakeClaude#PLANTED} as a credential, and nothing else.
     */
    private void buildScannerStub() throws Exception {
        var context = Files.createDirectory(directory.resolve("scanner-stub"));
        Files.writeString(context.resolve("asf-scan"), """
                #!/bin/sh
                if [ "$1" = find ]; then
                    # Only a search for a text: the files that hold it.
                    text=$(printf '%%s' "$2" | sed -n 's/.*"text":"\\([^"]*\\)".*/\\1/p')
                    matches=$(git grep --cached -l -F -e "$text" | awk \\
                        '{printf "%%s{\\"path\\":\\"%%s\\",\\"name\\":\\"\\",\\"version\\":\\"\\"}", sep, $0; sep=","}')
                    printf '{"format":"asf-find/1","vulnerabilityData":null,"matches":[%%s],"more":false,' "$matches"
                    printf '"unread":[],"failed":[]}\\n'
                    exit 0
                fi
                if git grep --cached -q SLOW-SCAN; then sleep 20; fi
                secrets=$(git grep --cached -n '%s' | awk -F: \\
                    '{printf "%%s{\\"rule\\":\\"planted\\",\\"path\\":\\"%%s\\",\\"line\\":%%s}", sep, $1, $2; sep=","}')
                printf '{"format":1,"vulnerabilityData":"%%s","failed":[],"secrets":[%%s],"code":[],' \\
                    "$(date -u +%%F)" "$secrets"
                printf '"vulnerabilities":[],"dependencies":{"base":[],"change":[]},"unread":[],"unparsed":[]}\\n'
                """.formatted(FakeClaude.PLANTED));
        Files.writeString(context.resolve("Containerfile"), """
                FROM docker.io/library/maven:3-eclipse-temurin-25
                COPY --chmod=0755 asf-scan /usr/local/bin/asf-scan
                """);
        var build = new ProcessBuilder(cli, "build", "--file", "Containerfile", "--tag", SCANNER_IMAGE, ".")
                .directory(context.toFile())
                .redirectErrorStream(true)
                .redirectOutput(directory.resolve("scanner-stub.log").toFile())
                .start();
        if (build.waitFor() != 0) {
            throw new IllegalStateException(
                    "The stub of the scanners could not be built: " + Files.readString(directory.resolve("scanner-stub.log")));
        }
    }

    /** The shipped workflows, for a test about specifications: {@code simple@2.0.0} begins with one. */
    static Path shippedWorkflows() {
        return ROOT.resolve("config/workflows");
    }

    /**
     * A directory below {@code parent} with a policy of its own, which has the shipped rules and asks for an approval at
     * tier 3 only: for work on a definition without a gate that is to end without a person.
     */
    static Path policiesThatAskAtTierThreeOnly(Path parent) throws IOException {
        var policies = parent.resolve("policies");
        policy(policies, "1.0.0", "security: 3", """
                tests:
                  - {name: code, files: [App.java], tier: 2, approvals: []}
                  - {name: ci, files: [Jenkinsfile], tier: 3, approvals: [security]}
                """);
        return policies;
    }

    /** Writes a policy version with the shipped rules and these approvals, one per line, and tests. */
    static void policy(Path policies, String version, String approvals, String tests) throws IOException {
        var shipped = Files.readString(ROOT.resolve("config/policies/1.0.0/policy.yaml"));
        var rules = shipped.substring(0, shipped.indexOf("\napprovals:") + 1);
        var folder = Files.createDirectories(policies.resolve(version));
        Files.writeString(folder.resolve("policy.yaml"), rules + "approvals:\n" + approvals.indent(2));
        Files.writeString(folder.resolve("tests.yaml"), tests);
    }

    /**
     * The shipped workflows up to {@code simple@1.2.0}, so that the work of a test starts with the Coder. A test about
     * specifications sets {@code ASF_WORKFLOWS_DIR} to {@link #shippedWorkflows()}.
     */
    private Path workflowsWithoutSpecification() throws IOException {
        var workflows = Files.createDirectory(directory.resolve("shipped-workflows"));
        try (var files = Files.newDirectoryStream(shippedWorkflows(), "*.yaml")) {
            for (var file : files) {
                // All of them need the Analyst, which some tests leave out.
                if (!file.endsWith("simple-2.0.0.yaml") && !file.endsWith("planned-1.0.0.yaml")
                        && !file.endsWith("standard-1.0.0.yaml") && !file.endsWith("standard-1.1.0.yaml")
                        && !file.endsWith("standard-1.2.0.yaml") && !file.endsWith("regulated-1.0.0.yaml")) {
                    Files.copy(file, workflows.resolve(file.getFileName()));
                }
            }
        }
        return workflows;
    }

    private void configure() throws IOException {
        environments.put(Service.CONTROL_PLANE, Map.ofEntries(
                Map.entry("SERVER_PORT", "" + ports.get(Service.CONTROL_PLANE)),
                Map.entry("ASF_DB_URL", postgres.getJdbcUrl()),
                Map.entry("ASF_DB_USER", postgres.getUsername()),
                Map.entry("ASF_DB_PASSWORD", postgres.getPassword()),
                Map.entry("ASF_EXECUTION_URL", url(Service.EXECUTION)),
                // Of its own, or factories that run side by side would want the same.
                Map.entry("ASF_PREVIEW_PORT", "" + previewPort),
                Map.entry("ASF_WORKFLOWS_DIR", workflowsWithoutSpecification().toString()),
                Map.entry("ASF_WORKFLOW", "simple"),
                Map.entry("ASF_AGENTS_DIR", ROOT.resolve("config/agents").toString()),
                Map.entry("ASF_ARTIFACT_TYPES_DIR", ROOT.resolve("config/artifact-types").toString()),
                Map.entry("ASF_POLICIES_DIR", ROOT.resolve("config/policies").toString()),
                Map.entry("ASF_QUALITY_FILE", ROOT.resolve("config/quality.yaml").toString()),
                Map.entry("ASF_MODEL_PRICES_FILE", ROOT.resolve("config/model-prices.yaml").toString()),
                Map.entry("ASF_RUN_LEASE", "3s"),
                Map.entry("ASF_REPOSITORIES_FILE", directory.resolve("repositories.yaml").toString()),
                Map.entry("ASF_GITHUB_APP_ID", APP_ID),
                Map.entry("ASF_GITHUB_APP_KEY_FILE", appKeyFile.toString()),
                Map.entry("ASF_GITHUB_API_URL", github.url()),
                Map.entry("ASF_GITHUB_URL", github.url()),
                // Accepted only because GitHub is on this machine. The tests wait for it; not shorter, as the check of
                // all open pull requests shares its thread with the delivery of events.
                Map.entry("ASF_GITHUB_POLL_INTERVAL", "PT3S"),
                // Set here, so that no variable of the machine counts. Above what any test spends, also the $2 of
                // the smoke test.
                Map.entry("ASF_WORK_ITEM_BUDGET_USD", "30"),
                Map.entry("ASF_RUN_BUDGET_USD", "5")));
        var gateway = new HashMap<>(Map.of(
                "ASF_LLM_GATEWAY_PORT", "" + ports.get(Service.LLM_GATEWAY),
                "ASF_CONTROL_PLANE_URL", url(Service.CONTROL_PLANE),
                "ASF_MODEL_PRICES_FILE", ROOT.resolve("config/model-prices.yaml").toString(),
                "ANTHROPIC_BASE_URL", modelUrl,
                "ASF_LLM_HEARTBEAT_INTERVAL", "500ms"));
        if (apiKey != null) {
            gateway.put("ANTHROPIC_API_KEY", apiKey);
        }
        environments.put(Service.LLM_GATEWAY, gateway);
        var execution = new HashMap<>(Map.of(
                "ASF_EXECUTION_PORT", "" + ports.get(Service.EXECUTION),
                "ASF_CONTAINER_CLI", cli,
                "ASF_SANDBOX_MEMORY", "512m",
                "ASF_SANDBOX_SCANNER_IMAGE", SCANNER_IMAGE,
                "ASF_REPOSITORIES_FILE", directory.resolve("repositories.yaml").toString()));
        // Set in both cases, so that no other variable of the machine counts.
        execution.put("ASF_SANDBOX_ISOLATION", isolation().ownsKernel() ? "own-kernel" : "shared-kernel");
        environments.put(Service.EXECUTION, execution);
        environments.put(Service.TOOL_GATEWAY, Map.of(
                "ASF_TOOL_GATEWAY_PORT", "" + ports.get(Service.TOOL_GATEWAY),
                "ASF_CONTROL_PLANE_URL", url(Service.CONTROL_PLANE),
                "ASF_EXECUTION_URL", url(Service.EXECUTION)));
        environments.put(Service.WORKER, Map.of(
                "ASF_TOOL_GATEWAY_URL", url(Service.TOOL_GATEWAY),
                "ASF_CONTROL_PLANE_URL", url(Service.CONTROL_PLANE),
                "ASF_LLM_GATEWAY_URL", proxy.url(),
                "ASF_WORKER_POLL_INTERVAL", "100ms"));
        var publicKeys = directory.resolve(".asf/public-keys").toString();
        for (var service : Service.values()) {
            var environment = new HashMap<>(environments.get(service));
            // Execution calls nobody, so it has no key.
            if (service != Service.EXECUTION) {
                environment.put("ASF_SERVICE_KEY_FILE", keyFile(service).toString());
            }
            if (service == Service.CONTROL_PLANE) {
                environment.put("ASF_USERS_FILE", directory.resolve(".asf/users.yaml").toString());
            }
            if (List.of(Service.CONTROL_PLANE, Service.LLM_GATEWAY, Service.EXECUTION).contains(service)) {
                environment.put("ASF_SERVICE_PUBLIC_KEYS_DIR", publicKeys);
            }
            environments.put(service, environment);
        }
        if (issues) {
            var environment = new HashMap<>(environments.get(Service.CONTROL_PLANE));
            // Every comment leads to the portal, which these tests do not use: one page stands for it.
            var portal = Files.createDirectory(directory.resolve("portal-issues"));
            Files.writeString(portal.resolve("index.html"), "<!doctype html><title>Portal</title>");
            environment.put("ASF_PUBLIC_URL", url(Service.CONTROL_PLANE));
            environment.put("ASF_PORTAL_DIR", portal.toString());
            environment.put("ASF_ISSUE_REPORT_INTERVAL", "1s");
            environments.put(Service.CONTROL_PLANE, environment);
        }
        if (slack != null) {
            var environment = new HashMap<>(environments.get(Service.CONTROL_PLANE));
            var botToken = Files.writeString(directory.resolve("slack-bot-token"), FakeSlack.BOT_TOKEN);
            var appToken = Files.writeString(directory.resolve("slack-app-token"), FakeSlack.APP_TOKEN);
            // Every message leads to the portal, which these tests do not use: one page stands for it.
            var portal = Files.createDirectory(directory.resolve("portal-page"));
            Files.writeString(portal.resolve("index.html"), "<!doctype html><title>Portal</title>");
            environment.put("ASF_SLACK_BOT_TOKEN_FILE", botToken.toString());
            environment.put("ASF_SLACK_APP_TOKEN_FILE", appToken.toString());
            environment.put("ASF_SLACK_API_URL", slack.url());
            environment.put("ASF_GATE_REMINDER", "1m");
            environment.put("ASF_PUBLIC_URL", url(Service.CONTROL_PLANE));
            environment.put("ASF_PORTAL_DIR", portal.toString());
            environments.put(Service.CONTROL_PLANE, environment);
        }
        settings.forEach((service, extra) -> {
            var environment = new HashMap<>(environments.get(service));
            environment.putAll(extra);
            environments.put(service, environment);
        });
    }

    private void createRepository() throws Exception {
        var repository = Files.createDirectory(directory.resolve("demo"));
        content.createIn(repository);
        // Another one, for a project beside the work on the first.
        content.createIn(Files.createDirectory(directory.resolve("notes")));
        // The same content on GitHub, which the sandboxes clone from as from any URL.
        var work = Files.createDirectory(directory.resolve("pr"));
        content.createIn(work);
        var generator = java.security.KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var keys = generator.generateKeyPair();
        appKeyFile = directory.resolve("github-app.pem");
        Files.writeString(appKeyFile, "-----BEGIN PRIVATE KEY-----\n"
                + java.util.Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(keys.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n");
        github = new FakeGitHub(directory.resolve("github"), APP_ID, keys.getPublic());
        github.create("acme/pr", work);
        var further = new StringBuilder();
        for (var repositoryOfCampaigns : new java.util.TreeMap<>(campaigned).entrySet()) {
            var name = repositoryOfCampaigns.getKey();
            var copy = Files.createDirectory(directory.resolve(name));
            content.createIn(copy);
            for (var file : repositoryOfCampaigns.getValue().entrySet()) {
                Files.writeString(copy.resolve(file.getKey()), file.getValue());
            }
            for (var command : List.of(
                    List.of("git", "add", "."),
                    List.of("git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "files"))) {
                assertThat(new ProcessBuilder(command).directory(copy.toFile()).start().waitFor()).isZero();
            }
            github.create("acme/" + name, copy);
            further.append("""
                    asf.sandbox.repositories.%1$s.url: %2$s/acme/%1$s.git
                    asf.sandbox.repositories.%1$s.github: acme/%1$s
                    asf.sandbox.repositories.%1$s.base: main
                    """.formatted(name, github.url()));
        }
        Files.writeString(directory.resolve("repositories.yaml"), """
                asf.sandbox.repositories.demo.url: %s
                asf.sandbox.repositories.notes.url: %s
                asf.sandbox.repositories.pr.url: %s/acme/pr.git
                asf.sandbox.repositories.pr.github: acme/pr
                asf.sandbox.repositories.pr.base: main
                asf.sandbox.repositories.pr.builds.rerun: true
                %s%s""".formatted(
                        repository, directory.resolve("notes"), github.url(),
                        watching ? "asf.sandbox.repositories.pr.builds.watch: true\n" : "", further)
                        + (merging ? "asf.sandbox.repositories.pr.checks[0]: test\n" : "")
                        + (issues
                                ? "asf.sandbox.repositories.pr.issues.label: factory\n"
                                        + "asf.sandbox.repositories.pr.issues.max-open: 2\n"
                                : ""));
    }

    /** Keys, one user of each role and an approver for each role of the gates, as an installation creates them. */
    private void createIdentities() throws Exception {
        identities("", "init");
        operatorToken = user("e2e", "operator");
        secondOperatorToken = user("e2e-operator", withSlack(OPERATOR_ACCOUNT, "operator"));
        if (merging) {
            guardToken = user("e2e-guard", "operator", "security");
        }
        requesterToken = user("e2e-requester", issues
                ? withSlack(REQUESTER_ACCOUNT, "requester", "--github", "requester-gh")
                : withSlack(REQUESTER_ACCOUNT, "requester"));
        if (incidents) {
            // A monitor has no password.
            monitorToken = identities("", "add-user", "e2e-monitor", "monitor");
            onCallToken = user("e2e-on-call", "requester", "on-call");
        }
        // With the logins that the approvers have on the platform: needed when people committed to a pull request.
        codeOwnerToken = user(
                "e2e-code-owner",
                withSlack(CODE_OWNER_ACCOUNT, "requester", "code-owner", "--github", "code-owner-gh"));
        securityToken = user("e2e-security", "requester", "security", "--github", "security-gh");
        // Somebody who writes to a pull request, and who then may not approve it.
        // Has the role security and requests work of its own, for what a requester may not do about it.
        leadToken = user("e2e-lead", "requester", "security");
        // Approves the scope of iterations.
        productOwnerToken = user("e2e-product-owner", "requester", "product-owner");
        // Sign off releases.
        releaseManagerToken = user("e2e-release-manager", "requester", "release-manager");
        qaLeadToken = user("e2e-qa-lead", "requester", "qa-lead");
        committerToken = user(
                "e2e-committer",
                withSlack(COMMITTER_ACCOUNT, "requester", "code-owner", "--github", "committer-gh"));
    }

    private String[] withSlack(String account, String... roleAndMore) {
        var arguments = new ArrayList<>(List.of(roleAndMore));
        if (slack != null) {
            arguments.addAll(List.of("--slack", account));
        }
        return arguments.toArray(String[]::new);
    }

    /** The name and password with which the holder of this token signs in to the portal. */
    Login loginOf(String token) {
        return new Login(names.get(token), "the password of " + names.get(token));
    }

    record Login(String name, String password) {}

    private final Map<String, String> names = new java.util.concurrent.ConcurrentHashMap<>();

    private String user(String name, String... roleAndMore) throws Exception {
        var arguments = new ArrayList<>(List.of("add-user", name));
        arguments.addAll(List.of(roleAndMore));
        var token = identities("", arguments.toArray(String[]::new));
        names.put(token, name);
        identities(loginOf(token).password() + "\n", "set-password", name);
        return token;
    }

    private String identities(String input, String... arguments) throws Exception {
        var command = new ArrayList<>(
                List.of("sh", ROOT.resolve("scripts/identities.sh").toString()));
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command)
                .directory(directory.toFile())
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .start();
        try (var in = process.getOutputStream()) {
            in.write(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        var output = new String(process.getInputStream().readAllBytes()).strip();
        assertThat(process.waitFor()).isZero();
        return output;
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

    private static Path logOf(Instance instance) {
        var name = Path.of(instance.service().module).getFileName().toString();
        var suffix = instance.number() == 0 ? "" : "-" + (instance.number() + 1);
        return Path.of("target/%s%s.log".formatted(name, suffix));
    }

    private void launch(Instance instance) throws IOException {
        var service = instance.service();
        var name = Path.of(service.module).getFileName().toString();
        var jar = ROOT.resolve(service.module)
                .resolve("target/%s-%s.jar".formatted(name, System.getProperty("asf.version")));
        var builder = new ProcessBuilder(
                        Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-jar", jar.toString())
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(logOf(instance).toFile()));
        builder.environment().put("ASF_MANAGEMENT_PORT", "" + managementPorts.get(instance));
        // Set or removed here, so that no variable of the machine counts.
        if (collectorUrl == null) {
            builder.environment().remove("ASF_OTLP_ENDPOINT");
        } else {
            builder.environment().put("ASF_OTLP_ENDPOINT", collectorUrl);
            // A test does not wait a minute for the metrics.
            builder.environment().put("MANAGEMENT_OTLP_METRICS_EXPORT_STEP", "2s");
        }
        builder.environment().putAll(environments.get(service));
        if (service == Service.CONTROL_PLANE) {
            // As in a container: the executor ID follows from it.
            builder.environment().remove("ASF_EXECUTOR_ID");
            builder.environment().put("HOSTNAME", executor(instance.number()));
            if (instance.number() > 0) {
                var own = replicaPorts.get(instance.number());
                builder.environment().put("SERVER_PORT", "" + own.get(0));
                builder.environment().put("ASF_PREVIEW_PORT", "" + own.get(1));
            }
        }
        builder.environment().putAll(overrides.getOrDefault(service, Map.of()));
        processes.put(instance, builder.start());
    }

    private void awaitReady(Service service) {
        awaitReady(service, url(service));
        if (service == Service.CONTROL_PLANE && controlPlaneProxy != null) {
            // The proxy answers for any of them.
            processes.forEach((instance, process) -> {
                if (instance.service() == service && process.isAlive()) {
                    int port = instance.number() == 0 ? ports.get(service) : replicaPorts.get(instance.number()).get(0);
                    awaitReady(service, "http://localhost:" + port);
                }
            });
        }
    }

    private void awaitReady(Service service, String url) {
        await().atMost(Duration.ofSeconds(60))
                .ignoreExceptionsInstanceOf(ResourceAccessException.class)
                .until(() -> client(service)
                        .baseUrl(url)
                        .build()
                        .get()
                        .uri("/")
                        .exchange((_, _) -> true));
    }

    /** Sandboxes are isolated only when a runtime for that is named, as most machines have none. */
    static DockerRuntime.Isolation isolation() {
        var runtime = System.getenv("ASF_SANDBOX_RUNTIME");
        return runtime == null || runtime.isBlank()
                ? DockerRuntime.Isolation.sharedKernel()
                : DockerRuntime.Isolation.ownKernel(runtime);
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

    /**
     * A free port for each service that listens, and one for the health of each process. All are held open
     * together, so that no two get the same. A process binds its port only seconds later, so factories that run side
     * by side each need their own ports, as {@code ASF_E2E_PORTS} gives them.
     */
    private void choosePorts() throws IOException {
        var sockets = new ArrayList<ServerSocket>();
        try {
            for (var service : Service.values()) {
                if (service != Service.WORKER) {
                    var socket = freePort();
                    sockets.add(socket);
                    ports.put(service, socket.getLocalPort());
                }
                for (int number = 0; number < count(service); number++) {
                    var socket = freePort();
                    sockets.add(socket);
                    managementPorts.put(new Instance(service, number), socket.getLocalPort());
                }
            }
            var preview = freePort();
            sockets.add(preview);
            previewPort = preview.getLocalPort();
            if (controlPlanes > 1) {
                var apis = new ArrayList<>(List.of(ports.get(Service.CONTROL_PLANE)));
                for (int number = 1; number < controlPlanes; number++) {
                    var api = freePort();
                    sockets.add(api);
                    var previews = freePort();
                    sockets.add(previews);
                    replicaPorts.put(number, List.of(api.getLocalPort(), previews.getLocalPort()));
                    apis.add(api.getLocalPort());
                }
                // Longer than any call: it stands for what finds a living replica, not for one that cuts calls.
                controlPlaneProxy = new IdleProxy(apis, Duration.ofMinutes(30));
            }
            // While the ports are held, or the proxy could get one of them before its process has bound it.
            // Its idle timeout is far shorter than a long answer, so that only heartbeats keep a call open.
            proxy = new IdleProxy(ports.get(Service.LLM_GATEWAY), Duration.ofSeconds(2));
        } finally {
            for (var socket : sockets) {
                socket.close();
            }
        }
    }

    /** The next port to try in {@code ASF_E2E_PORTS}; not reused soon by a later factory of the same tests. */
    private static int nextPort;

    /** A free port: of the range {@code ASF_E2E_PORTS} ({@code first-last}) if set, otherwise any. */
    private static synchronized ServerSocket freePort() throws IOException {
        var range = System.getenv("ASF_E2E_PORTS");
        if (range == null || range.isBlank()) {
            return new ServerSocket(0);
        }
        var ends = range.split("-");
        var first = Integer.parseInt(ends[0]);
        var count = Integer.parseInt(ends[1]) - first + 1;
        for (var attempt = 0; attempt < count; attempt++) {
            try {
                return new ServerSocket(first + nextPort++ % count);
            } catch (BindException _) {
                // Somebody else has it.
            }
        }
        throw new IOException("No free port in ASF_E2E_PORTS " + range);
    }
}
