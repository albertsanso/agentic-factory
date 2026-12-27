package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import dev.asf.execution.adapter.kubernetes.ClusterSettings;
import dev.asf.execution.adapter.kubernetes.KubernetesRuntime;
import dev.asf.execution.core.domain.model.Program;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * The factory with its sandboxes on the cluster of {@code scripts/cluster.sh up}: an intent is delivered there, both
 * nodes are used, and a lost node costs a run one attempt. Only with {@code -Pcluster}.
 */
class ClusterIT {

    private static final String IMAGE = "docker.io/library/maven:3-eclipse-temurin-25";
    private static final Path CLUSTER = Path.of(System.getenv("ASF_CLUSTER_DIR") != null
            ? System.getenv("ASF_CLUSTER_DIR")
            : System.getProperty("user.home") + "/.cache/asf-cluster");

    private static FakeClaude claude;
    private static Factory factory;
    private static RestClient http;
    /** Exists once something ran the container tool for execution. */
    private static Path containerToolUsed;

    @TempDir
    static Path repositories;

    @BeforeAll
    static void startFactory() throws Exception {
        assertThat(CLUSTER.resolve("execution.kubeconfig"))
                .as("there is no test cluster; run scripts/cluster.sh up")
                .exists();
        containerToolUsed = repositories.resolve("container-tool-used");
        var tool = repositories.resolve("container-tool");
        Files.writeString(tool, "#!/bin/sh\ntouch '" + containerToolUsed + "'\nexit 1\n");
        assertThat(tool.toFile().setExecutable(true)).isTrue();
        claude = new FakeClaude();
        factory = new Factory(claude.url(), repositories, Factory::writeReadme, "test-key", Map.of(Service.EXECUTION, Map.of(
                "ASF_SANDBOX_PLATFORM", "kubernetes",
                "ASF_SANDBOX_KUBECONFIG", CLUSTER.resolve("execution.kubeconfig").toString(),
                "ASF_SANDBOX_ISOLATION", "own-kernel",
                "ASF_CONTAINER_CLI", tool.toString())));
        factory.start();
        http = factory.api();
        // The stub of the scanners, which the factory has just built, for the checks of the workflow.
        run(Path.of(System.getProperty("asf.root"), "scripts/cluster.sh").toString(), "load",
                "localhost/asf-test/scanner-stub:e2e");
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        if (claude != null) {
            claude.close();
        }
    }

    @Test
    void deliversAnIntentOnTheCluster() throws Exception {
        var item = submit("Add a health endpoint");

        awaitDone(item, 240);

        var patch = http.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
        assertThat(patch).contains("+++ b/greet.sh");
        // The sandboxes were pods: the cluster tells of their start, and nothing asked the container tool.
        assertThat(admin("get", "events", "--namespace=asf-sandboxes", "--field-selector=reason=Scheduled"))
                .contains("asf-");
        assertThat(containerToolUsed).doesNotExist();
        await().atMost(Duration.ofSeconds(60)).until(() -> factory.sandboxes().isEmpty());
    }

    @Test
    void spreadsSandboxesThatOneNodeDoesNotHoldOverBothNodes() throws Exception {
        // Each asks for two fifths of what a node can give, so that a node holds two.
        var allocatable = admin("get", "node", "asf-test-worker", "--output=jsonpath={.status.allocatable.memory}")
                .strip();
        assertThat(allocatable).endsWith("Ki");
        var memory = Long.parseLong(allocatable.replace("Ki", "")) * 2 / 5 / 1024 + "m";
        var runtime = runtime(memory);
        var names = new ArrayList<String>();
        try {
            var nodes = new HashSet<String>();
            for (var i = 0; i < 3; i++) {
                names.add(start(runtime));
                nodes.add(node(names.getLast()));
            }

            assertThat(nodes).containsExactlyInAnyOrder("asf-test-worker", "asf-test-worker2");
        } finally {
            names.forEach(runtime::remove);
        }
    }

    @Test
    void aStoppedNodeCostsItsRunOneAttemptAndLeavesSandboxesElsewhereAlone() throws Exception {
        var engine = Factory.containerCli();
        var runtime = runtime("256m");
        var bystanders = new ArrayList<String>();
        String stopped = null;
        // The node stops while the agent waits for the model. Before that the sandbox is still being prepared, and losing
        // it then costs no attempt: it is made again elsewhere.
        var asked = new CompletableFuture<Void>();
        var answer = new CompletableFuture<Void>();
        claude.gate = _ -> {
            asked.complete(null);
            return answer;
        };
        try {
            var item = submit("Add a health endpoint on a node that stops");
            asked.get(90, TimeUnit.SECONDS);
            assertThat(factory.sandboxes()).hasSize(1);
            var lost = node(factory.sandboxes().iterator().next());
            // A sandbox of nobody's run on the other node.
            String bystander = null;
            for (var i = 0; i < 6 && bystander == null; i++) {
                bystanders.add(start(runtime));
                bystander = node(bystanders.getLast()).equals(lost) ? null : bystanders.getLast();
            }
            assertThat(bystander).as("a sandbox on the other node").isNotNull();

            stopped = lost;
            run(engine, "stop", "--time", "0", lost);
            answer.complete(null);

            awaitDone(item, 420);

            assertThat(attempts(item)).filteredOn(attempt -> attempt == 2).hasSize(1);
            assertThat(attempts(item)).allMatch(attempt -> attempt <= 2);
            var said = runtime.run(
                    bystander, new Program(List.of("echo", "undisturbed"), null, Duration.ofSeconds(20), 1000));
            assertThat(said.stdout()).isEqualTo("undisturbed\n");
        } finally {
            answer.complete(null);
            claude.gate = _ -> CompletableFuture.completedFuture(null);
            if (stopped != null) {
                run(engine, "start", stopped);
            }
            bystanders.forEach(runtime::remove);
        }
    }

    /**
     * A factory of its own on the same cluster, whose repository has an application: the factory tests it end to end
     * before the gate, and a person previews it there, both through the door of its pod.
     */
    @Test
    void testsAndPreviewsAnApplicationOnTheCluster(@TempDir Path directory) throws Exception {
        var portal = Files.createDirectories(directory.resolve("portal"));
        Files.writeString(portal.resolve("index.html"), "<!doctype html><title>Portal</title>");
        var workflows = Files.createDirectory(directory.resolve("workflows"));
        try (var shipped = Files.newDirectoryStream(Factory.shippedWorkflows(), "*.yaml")) {
            for (var file : shipped) {
                if (!file.getFileName().toString().matches("(simple-2|planned-|standard-).*")) {
                    Files.copy(file, workflows.resolve(file.getFileName()));
                }
            }
        }
        Files.writeString(
                workflows.resolve("simple-1.3.0.yaml"),
                Files.readString(Factory.shippedWorkflows().resolve("simple-1.2.0.yaml"))
                        .replace("version: 1.2.0", "version: 1.3.0")
                        .replace("checks: [secrets, code, dependencies, tests]", "checks: [secrets, tests, end-to-end]"));
        var repositories = directory.resolve("tested-repositories.yaml");
        Files.writeString(repositories, """
                asf.sandbox.repositories.app:
                  url: %s
                  preview:
                    start: [java, App.java]
                    port: 8080
                    ready: /greet
                  end-to-end:
                    command: [sh, -c, "curl -sSf http://localhost:8080/greet | grep hello"]
                """.formatted(directory.resolve("demo")));
        var settings = Map.of(
                Service.CONTROL_PLANE,
                Map.of("ASF_PORTAL_DIR", portal.toString(),
                        "ASF_WORKFLOWS_DIR", workflows.toString(),
                        "ASF_REPOSITORIES_FILE", repositories.toString()),
                Service.EXECUTION,
                Map.of("ASF_REPOSITORIES_FILE", repositories.toString(),
                        "ASF_SANDBOX_PLATFORM", "kubernetes",
                        "ASF_SANDBOX_KUBECONFIG", CLUSTER.resolve("execution.kubeconfig").toString(),
                        "ASF_SANDBOX_ISOLATION", "own-kernel",
                        // The image of the proxy, which is that of the door and which the script loaded.
                        "ASF_SANDBOX_EGRESS_PROXY_IMAGE", "localhost/asf-test/egress-proxy:cluster"));
        try (var model = new FakeClaude();
                var tested =
                        new Factory(model.url(), directory, VerificationIT::application, "test-key", settings)) {
            tested.start();
            var api = tested.api();
            var item = api.post().uri("/intents")
                    .body(Map.of("repository", "app", "text", "Preview intent: greet"))
                    .retrieve().body(JsonNode.class).path("id").asString();
            PreviewIT.awaitOpenGate(tested, item);
            var verifications =
                    api.get().uri("/work-items/{id}/verifications", item).retrieve().body(JsonNode.class);
            assertThat(verifications.path(0).path("criteria").toString()).contains("end-to-end", "passed");

            api.post().uri("/work-items/{id}/preview", item).retrieve().toBodilessEntity();
            PreviewIT.awaitState(api, item, "RUNNING");
            var host = "p-" + item + ".preview.localhost";
            var cookie = PreviewIT.visit(tested, item, host);
            assertThat(PreviewIT.get(tested, host, "/greet", cookie)).contains("hello one");

            api.post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();
            PreviewIT.awaitState(api, item, "ENDED");
            await().atMost(Duration.ofSeconds(90)).until(() -> admin(
                            "get", "pods", "--namespace=asf-sandboxes", "--output=name")
                    .lines()
                    .noneMatch(line -> line.startsWith("pod/asf-") && !line.startsWith("pod/asf-test-")));
        }
    }

    private static KubernetesRuntime runtime(String memory) {
        return new KubernetesRuntime(new ClusterSettings(
                "kubectl", CLUSTER.resolve("execution.kubeconfig"), "asf-sandboxes", "asf-sandbox",
                "asf-sandbox-egress", "100m", Duration.ofMinutes(2), memory, "1", "64m", Duration.ofMinutes(15),
                null));
    }

    private static String start(KubernetesRuntime runtime) {
        var name = "asf-test-cluster-" + UUID.randomUUID().toString().substring(0, 8);
        runtime.start(name, IMAGE, "0".repeat(40), List.of());
        return name;
    }

    private static String node(String pod) throws Exception {
        return admin("get", "pod", pod, "--namespace=asf-sandboxes", "--output=jsonpath={.spec.nodeName}").strip();
    }

    private static List<Integer> attempts(String item) throws Exception {
        var attempts = new ArrayList<Integer>();
        try (var connection = factory.database();
                var statement = connection.prepareStatement(
                        "select attempt from agent_execution.run where work_item_id = ?::uuid")) {
            statement.setString(1, item);
            try (var rows = statement.executeQuery()) {
                while (rows.next()) {
                    attempts.add(rows.getInt(1));
                }
            }
        }
        return attempts;
    }

    private static String submit(String text) {
        return http.post()
                .uri("/intents")
                .body(Map.of("repository", "demo", "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    /** Waits until the work item is done, and approves what a gate asks for on the way. */
    private static void awaitDone(String id, int seconds) {
        await().atMost(Duration.ofSeconds(seconds)).pollInterval(Duration.ofMillis(500)).until(() -> {
            var status = http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class).path("status").asString();
            if (status.equals("AWAITING_APPROVAL")) {
                factory.approve(id);
            }
            return status.equals("DONE");
        });
    }

    private static String admin(String... arguments) throws Exception {
        var command = new ArrayList<>(List.of("kubectl", "--kubeconfig=" + CLUSTER.resolve("admin.kubeconfig")));
        command.addAll(List.of(arguments));
        return run(command.toArray(String[]::new));
    }

    private static String run(String... command) throws IOException, InterruptedException {
        var process = new ProcessBuilder(command).redirectErrorStream(true).start();
        var output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).as(output).isZero();
        return output;
    }
}
