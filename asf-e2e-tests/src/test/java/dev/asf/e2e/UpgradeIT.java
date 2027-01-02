package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.toolgateway.adapter.mcp.FakeMcpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.http.HttpClient;
import java.util.regex.Pattern;
import java.net.http.HttpResponse;
import java.net.http.HttpRequest;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer.OrderAnnotation;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The deployment of {@code deploy/}, from its images, as an operator runs it: PostgreSQL and the five processes in
 * containers, with {@code FakeClaude} in place of the API. Only in the profile {@code upgrade}: it builds images, and
 * a run takes minutes.
 */
@TestMethodOrder(OrderAnnotation.class)
class UpgradeIT {

    private static final Path ROOT = Path.of(System.getProperty("asf.root", "..")).toAbsolutePath().normalize();
    private static final String PASSWORD = "the password of the operator";
    private static final String OLD = "it-old";
    private static final String NEW = "it-new";
    private static final String PROXY = "control-plane-proxy";
    private static final String[] SERVICES = {"control-plane", "llm-gateway", "tool-gateway", "execution", "agent-worker"};
    // Building the images of a release is the longest command.
    private static final Duration COMMAND_LIMIT = Duration.ofMinutes(30);
    // "compose up" waits for containers to become healthy without a limit of its own.
    private static final Duration COMPOSE_LIMIT = Duration.ofMinutes(6);

    private static String cli;
    private static Instant started;
    private static String project;
    private static FakeClaude claude;
    private static Path install;
    private static Path repositories;
    private static int apiPort;
    private static String operatorToken;
    private static String approverToken;
    /** Of somebody who is in no project. */
    private static String outsiderToken;
    private static RestClient api;

    @BeforeAll
    static void install() throws Exception {
        // Only rootless Podman is supported: the socket of Docker would equal root on the host.
        cli = "podman";
        started = Instant.now();
        project = "asfit" + Long.toString(System.currentTimeMillis(), 36);
        claude = new FakeClaude(InetAddress.getByName("0.0.0.0"));

        // A checkout of its own: prepare.sh writes secrets and settings into it.
        install = Files.createTempDirectory("asf-install-");
        copy(ROOT.resolve("deploy"), install.resolve("deploy"));
        copy(ROOT.resolve("config"), install.resolve("config"));
        copy(ROOT.resolve("scripts"), install.resolve("scripts"));
        Files.deleteIfExists(install.resolve("deploy/.env"));
        deleteTree(install.resolve("deploy/run"));
        deleteTree(install.resolve("deploy/build"));

        repositories = Files.createDirectory(install.resolve("repositories"));
        Factory.writeReadme(Files.createDirectory(repositories.resolve("demo")));
        Files.writeString(install.resolve("config/repositories.yaml"),
                "asf.sandbox.repositories.demo.url: " + repositories.resolve("demo") + "\n");

        run(install, Map.of(), "sh", "scripts/identities.sh", "init");
        operatorToken = lastLine(run(install, Map.of(), "sh", "scripts/identities.sh", "add-user", "it", "operator"));
        approverToken = lastLine(run(install, Map.of(),
                "sh", "scripts/identities.sh", "add-user", "it-approver", "requester", "code-owner", "security"));
        outsiderToken = lastLine(run(install, Map.of(),
                "sh", "scripts/identities.sh", "add-user", "it-outsider", "requester"));
        run(install, Map.of("PASSWORD", PASSWORD), "sh", "-c",
                "printf '%s\\n' \"$PASSWORD\" | sh scripts/identities.sh set-password it");
        run(install, Map.of(), "sh", "deploy/prepare.sh");

        apiPort = freePort();
        // What prepare.sh wrote, but for these settings.
        var settings = Map.of(
                "ASF_API_PORT", "" + apiPort,
                "ASF_TAG", OLD,
                "ASF_WORKER_CONCURRENCY", "2",
                "ASF_LOCAL_REPOSITORIES", repositories.toString());
        var environment = new ArrayList<>(Files.readAllLines(install.resolve("deploy/.env")).stream()
                .filter(line -> settings.keySet().stream().noneMatch(key -> line.startsWith(key + "=")))
                .toList());
        settings.forEach((key, value) -> environment.add(key + "=" + value));
        Files.write(install.resolve("deploy/.env"), environment);
        Files.writeString(install.resolve("deploy/run/env/llm-gateway.env"), "ANTHROPIC_API_KEY=test-key\n");
        // The model runs on this machine, and the gateway reaches it through the host.
        Files.writeString(install.resolve("deploy/compose.test.yaml"), """
                services:
                  llm-gateway:
                    environment:
                      ANTHROPIC_BASE_URL: http://host.docker.internal:%d
                    extra_hosts:
                      - "host.docker.internal:host-gateway"
                  agent-worker:
                    environment:
                      ASF_WORKER_POLL_INTERVAL: 200ms
                """.formatted(claude.port()));

        // Two releases that differ in their tag only; the images are built from the jars of this build.
        run(ROOT, Map.of("ASF_TAG", OLD), "deploy/build.sh");
        run(ROOT, Map.of(), cli, "tag", "asf/scanner:" + OLD, "asf/scanner:" + NEW);
        // Work that starts before the upgrade follows the process of an early release, which has no checks and no gate.
        Files.delete(install.resolve("config/workflows/simple-1.1.0.yaml"));
        Files.delete(install.resolve("config/workflows/simple-1.2.0.yaml"));
        // And an installation may have no workflow for reviews, as one with its own definitions has none.
        Files.delete(install.resolve("config/workflows/review-1.0.0.yaml"));
        // Nor one for requests for tests, nor the key of the quality rules that came with them.
        Files.delete(install.resolve("config/workflows/tests-1.0.0.yaml"));
        // Nor the specifications, with the Analyst that writes them and the Tester that reports on their criteria.
        Files.delete(install.resolve("config/workflows/simple-2.0.0.yaml"));
        // Nor plans, with the Planner and the types of what it and the tasks produce.
        Files.delete(install.resolve("config/workflows/planned-1.0.0.yaml"));
        deleteTree(install.resolve("config/agents/planner"));
        deleteTree(install.resolve("config/artifact-types/plan"));
        // Nor what projects need: a policy with risk classes, and the second template.
        Files.delete(install.resolve("config/workflows/standard-1.0.0.yaml"));
        // Nor iterations, with the template that has approvers of a scope and the agent that proposes one.
        Files.delete(install.resolve("config/workflows/standard-1.1.0.yaml"));
        deleteTree(install.resolve("config/agents/iteration-planner"));
        deleteTree(install.resolve("config/artifact-types/scope-proposal"));
        deleteTree(install.resolve("config/policies/1.1.0"));
        deleteTree(install.resolve("config/agents/analyst"));
        // Nor diagnoses of failed builds, with their agent and type.
        Files.delete(install.resolve("config/workflows/diagnosis-1.0.0.yaml"));
        deleteTree(install.resolve("config/agents/build-analyst"));
        deleteTree(install.resolve("config/artifact-types/diagnosis"));
        deleteTree(install.resolve("config/agents/tester/1.3.0"));
        // Nor incidents, with their agent and type.
        Files.delete(install.resolve("config/workflows/incident-1.0.0.yaml"));
        deleteTree(install.resolve("config/agents/sre"));
        deleteTree(install.resolve("config/artifact-types/incident-report"));
        // Nor releases and signatures, with the templates that have them and the agent that writes release notes.
        Files.delete(install.resolve("config/workflows/standard-1.2.0.yaml"));
        Files.delete(install.resolve("config/workflows/regulated-1.0.0.yaml"));
        deleteTree(install.resolve("config/agents/release-writer"));
        deleteTree(install.resolve("config/artifact-types/release-notes"));
        var quality = install.resolve("config/quality.yaml");
        var rules = Files.readString(quality);
        var older = rules.replaceAll("(?m)^test-code:.*\n", "");
        assertThat(older).isNotEqualTo(rules);
        Files.writeString(quality, older);
        for (var service : SERVICES) {
            run(ROOT, Map.of(), cli, "tag", "asf/" + service + ":" + OLD, "asf/" + service + ":" + NEW);
        }
        compose("up", "-d");
        await().atMost(Duration.ofMinutes(5)).pollInterval(Duration.ofSeconds(2)).until(UpgradeIT::allReady);

        var requests = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        requests.setReadTimeout(Duration.ofSeconds(60));
        api = RestClient.builder()
                .baseUrl("http://127.0.0.1:" + apiPort)
                .requestFactory(requests)
                .defaultHeaders(headers -> headers.setBearerAuth(operatorToken))
                .build();
    }

    @AfterAll
    static void remove() throws Exception {
        if (install != null) {
            dumpContainers();
            try {
                for (var sandbox : sandboxes()) {
                    new ProcessBuilder(cli, "rm", "--force", sandbox).start().waitFor();
                }
            } catch (Exception | AssertionError e) {
                // Without its database, the deployment cannot name its sandboxes; they end with their lifetime.
                System.err.println("Sandboxes were not removed: " + e);
            }
            // Removed one by one, dependents first: podman-compose does not manage that in "down".
            for (var service : List.of(
                    "agent-worker", "tool-gateway", "llm-gateway", "execution", "control-plane", PROXY, "postgres")) {
                for (var name : run(ROOT, Map.of(), cli, "ps", "-a", "--filter", "label=com.docker.compose.project=" + project,
                                "--filter", "label=com.docker.compose.service=" + service, "--format", "{{.Names}}")
                        .lines().filter(line -> !line.isBlank()).toList()) {
                    // Podman may fail to clean up the network of a rootless container, and has removed it nevertheless.
                    new ProcessBuilder(cli, "rm", "--force", name).redirectErrorStream(true).start().waitFor();
                }
            }
            for (var network : run(ROOT, Map.of(), cli, "network", "ls", "--format", "{{.Name}}").lines()
                    .filter(name -> name.startsWith(project)).toList()) {
                new ProcessBuilder(cli, "network", "rm", network).start().waitFor();
            }
            new ProcessBuilder(cli, "volume", "rm", project + "_asf-db").start().waitFor();
            for (var service : java.util.stream.Stream.concat(java.util.Arrays.stream(SERVICES), java.util.stream.Stream.of("scanner"))
                    .toList()) {
                for (var tag : List.of(OLD, NEW)) {
                    new ProcessBuilder(cli, "rmi", "--force", "asf/" + service + ":" + tag).start().waitFor();
                }
            }
            deleteTree(install);
        }
        if (claude != null) {
            claude.close();
        }
    }

    @Test
    @Order(1)
    void everyProcessGetsOnlyItsOwnSecretsAndNetworks() throws Exception {
        assertSeparation();
    }

    /** It pushes branches with Git: over HTTPS, as its own user and with files in the temporary directory. */
    @Test
    @Order(1)
    void theControlPlaneHasAWorkingGitAndTheProcessesThatNeedNoneHaveNone() throws Exception {
        var commit = "set -e; test -x \"$(git --exec-path)/git-remote-https\"; export HOME=$(mktemp -d); cd $HOME; "
                + "git init -q --template=; echo a > a; git add a; "
                + "git -c user.name=t -c user.email=t@example.org commit -q -m t; git rev-list --count HEAD; rm -r $HOME";
        assertThat(run(ROOT, Map.of(), cli, "exec", container("control-plane"), "sh", "-c", commit).strip()).isEqualTo("1");
        for (var service : List.of("llm-gateway", "tool-gateway", "agent-worker")) {
            assertThat(run(ROOT, Map.of(), cli, "exec", container(service), "sh", "-c", "command -v git || echo none").strip())
                    .as(service).isEqualTo("none");
        }
    }

    @Test
    @Order(2)
    void aLocalRepositoryIsDeliveredAndASandboxSurvivesARestartOfExecution() throws Exception {
        claude.delayMillis = 2000;
        var item = submit("Restart execution");
        var sandbox = awaitSandbox();

        compose("restart", "execution");
        await().atMost(Duration.ofMinutes(2)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("execution"));

        assertThat(sandboxes()).contains(sandbox);
        assertIsolated(sandbox);
        awaitDone(item, Duration.ofMinutes(3));
        claude.delayMillis = 0;
    }

    @Test
    @Order(3)
    void aKilledControlPlaneIsStartedAgainAndCompletesItsWorkflow() throws Exception {
        var item = submit("Kill the control plane");
        await().atMost(Duration.ofSeconds(60)).until(() -> !callsFor("Kill the control plane").isEmpty());

        crash(container("control-plane"));

        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("control-plane"));
        awaitDone(item, Duration.ofMinutes(5));
    }

    private static List<String> agentVersions(String item) {
        return api.get().uri("/work-items/{id}/usage", item).retrieve().body(JsonNode.class)
                .path("agents")
                .valueStream()
                .map(agent -> agent.path("role").asString() + "@" + agent.path("version").asString())
                .toList();
    }

    @Test
    @Order(4)
    void anUpgradeUnderLoadLosesAndRepeatsNoWork() throws Exception {
        claude.delayMillis = 3000;
        // More than the one worker takes at once (2), so that some wait in the queue.
        var items = IntStream.range(0, 6).mapToObj(number -> submit("Upgrade under load " + number)).toList();
        await().atMost(Duration.ofSeconds(60)).until(() -> !callsFor("Upgrade under load").isEmpty());

        // The new release brings its workflows, which the control plane reads when it starts again.
        for (var workflow : List.of("simple-1.1.0.yaml", "simple-1.2.0.yaml")) {
            Files.copy(
                    ROOT.resolve("config/workflows").resolve(workflow),
                    install.resolve("config/workflows").resolve(workflow));
        }

        var upgrade = CompletableFuture.supplyAsync(() -> {
            try {
                return run(install, Map.of("COMPOSE_PROJECT_NAME", project,
                                "ASF_COMPOSE_FILES", install.resolve("deploy/compose.test.yaml").toString()),
                        "sh", "deploy/upgrade.sh", NEW);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        // Intents are accepted until the control plane stops, and wait in the queue after that.
        items.forEach(item -> awaitDone(item, Duration.ofMinutes(8)));
        upgrade.get(2, TimeUnit.MINUTES);

        for (var service : SERVICES) {
            assertThat(images(service)).as(service).allSatisfy(image -> assertThat(image).endsWith(":" + NEW));
        }
        // Two runs each: what started with simple@1.0.0 finishes without a check or a review.
        assertThat(attempts(items)).hasSize(2 * items.size()).containsOnly("1");
        // Its definition has no gate, and it waited all the same for those whom the policy names.
        for (var item : items) {
            var workItem = api.get().uri("/work-items/{id}", item).retrieve().body(JsonNode.class);
            assertThat(workItem.path("workflow").asString()).isEqualTo("simple@1.0.0");
            var gates = api.get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class);
            assertThat(gates).hasSize(1);
            assertThat(gates.get(0).path("stage").asString()).isEqualTo("test");
            assertThat(gates.get(0).path("policyVersion").asString()).isEqualTo("1.0.0");
            assertThat(gates.get(0).path("requiredRoles").toString()).isEqualTo("[\"code-owner\"]");
            assertThat(gates.get(0).path("decisions").get(0).path("approver").asString()).isEqualTo("it-approver");
        }

        var checked = submit("Checked after the upgrade");
        awaitDone(checked, Duration.ofMinutes(8));
        assertThat(attempts(List.of(checked))).hasSize(4);
        // The upgrade releases nothing new: new work gets the agents that it got before.
        assertThat(agentVersions(checked)).containsAll(agentVersions(items.getFirst()));
        assertThat(api.get().uri("/work-items/{id}/verifications", checked).retrieve().body(JsonNode.class))
                .hasSize(3)
                .allSatisfy(verification -> assertThat(verification.path("status").asString()).isEqualTo("PASSED"));
        // A run is stored before its sandbox is removed, so the work item can be done while a removal is under way. A
        // removal is repeated two minutes after its claim ended, for a sandbox that was still being created.
        await().atMost(Duration.ofMinutes(3)).untilAsserted(() -> assertThat(sandboxes()).isEmpty());
        assertSeparation();
    }

    @Test
    @Order(5)
    void workInFlightFinishesAsBeforeWhenReviewsBecomeAvailable() throws Exception {
        assertThat(reviewRequest()).satisfies(answer -> {
            assertThat(answer.get(0)).isEqualTo("409");
            assertThat(answer.get(1)).contains("not available");
        });
        claude.delayMillis = 3000;
        // Follows simple@1.2.0, which the upgrade brought, and is in its first stage.
        var item = submit("In flight when reviews arrive");
        await().atMost(Duration.ofSeconds(60)).until(() -> !callsFor("In flight when reviews arrive").isEmpty());

        Files.copy(
                ROOT.resolve("config/workflows/review-1.0.0.yaml"),
                install.resolve("config/workflows/review-1.0.0.yaml"));
        // As deploy/upgrade.sh does it: the workers finish their runs before the control plane is replaced.
        compose("stop", "agent-worker");
        compose("restart", "control-plane");
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("control-plane"));
        claude.delayMillis = 0;
        compose("start", "agent-worker");

        awaitDone(item, Duration.ofMinutes(8));
        assertThat(attempts(List.of(item))).hasSize(4).containsOnly("1");
        // Reviews are available now; this repository has no pull requests.
        assertThat(reviewRequest().get(0)).isEqualTo("400");
    }

    @Test
    @Order(6)
    void requestsForTestsAreRefusedUntilTheirWorkflowIsThere() throws Exception {
        assertThat(testsRequest()).satisfies(answer -> {
            assertThat(answer.get(0)).isEqualTo("409");
            assertThat(answer.get(1)).contains("no workflow");
        });

        Files.copy(
                ROOT.resolve("config/workflows/tests-1.0.0.yaml"),
                install.resolve("config/workflows/tests-1.0.0.yaml"));
        compose("restart", "control-plane");
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("control-plane"));

        // Now the repository is what is missing something: it says not how to measure its coverage.
        assertThat(testsRequest()).satisfies(answer -> {
            assertThat(answer.get(0)).isEqualTo("409");
            assertThat(answer.get(1)).contains("asf.sandbox.repositories.demo.coverage");
        });
    }

    @Test
    @Order(7)
    void thePortalIsServedAndASessionOutlivesARestart() throws Exception {
        var browser = HttpClient.newHttpClient();
        var root = "http://127.0.0.1:" + apiPort;
        var login = browser.send(
                HttpRequest.newBuilder(URI.create(root + "/portal/login")).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(login.statusCode()).isEqualTo(200);
        assertThat(login.headers().firstValue("Content-Security-Policy").orElse("")).contains("script-src 'self'");
        var script = Pattern.compile("src=\"(/portal/assets/[^\"]+\\.js)\"").matcher(login.body());
        assertThat(script.find()).as(login.body()).isTrue();
        assertThat(browser.send(HttpRequest.newBuilder(URI.create(root + script.group(1))).build(),
                                HttpResponse.BodyHandlers.discarding())
                        .statusCode())
                .isEqualTo(200);

        var signedIn = browser.send(
                HttpRequest.newBuilder(URI.create(root + "/session"))
                        .header("X-Asf-Portal", "1")
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString("{\"name\":\"it\",\"password\":\"" + PASSWORD + "\"}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(signedIn.statusCode()).isEqualTo(200);
        var cookie = signedIn.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
        compose("restart", "control-plane");
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("control-plane"));
        var session = browser.send(
                HttpRequest.newBuilder(URI.create(root + "/session")).header("Cookie", cookie).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(session.statusCode()).isEqualTo(200);
        assertThat(session.body()).contains("\"name\":\"it\"");

        for (var service : SERVICES) {
            var files = run(ROOT, Map.of(), cli, "run", "--rm", "--entrypoint", "sh", "asf/" + service + ":" + NEW,
                    "-c", "find / -xdev -path '*/portal/index.html' 2>/dev/null; true");
            if (service.equals("control-plane")) {
                assertThat(files.strip()).isEqualTo("/app/portal/index.html");
            } else {
                assertThat(files.strip()).as(service).isEmpty();
            }
        }
    }

    @Test
    @Order(8)
    void workInFlightFinishesWithoutAnAnalystWhenNewWorkStartsWithOne() throws Exception {
        claude.delayMillis = 3000;
        // Follows simple@1.2.0.
        var item = submit("In flight when specifications arrive");
        await().atMost(Duration.ofSeconds(60)).until(() -> !callsFor("In flight when specifications arrive").isEmpty());

        copy(ROOT.resolve("config/agents/analyst"), install.resolve("config/agents/analyst"));
        copy(ROOT.resolve("config/agents/tester/1.3.0"), install.resolve("config/agents/tester/1.3.0"));
        Files.copy(
                ROOT.resolve("config/workflows/simple-2.0.0.yaml"),
                install.resolve("config/workflows/simple-2.0.0.yaml"));
        // As deploy/upgrade.sh does it: the workers finish their runs before the control plane is replaced.
        compose("stop", "agent-worker");
        compose("restart", "control-plane");
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("control-plane"));
        claude.delayMillis = 0;
        compose("start", "agent-worker");

        awaitDone(item, Duration.ofMinutes(8));
        assertThat(attempts(List.of(item))).hasSize(4).containsOnly("1");
        assertThat(agentVersions(item)).noneMatch(agent -> agent.startsWith("analyst"));
        assertThat(specifications(item)).isEmpty();

        var specified = submit("Specified after the upgrade");
        awaitDone(specified, Duration.ofMinutes(8));
        assertThat(attempts(List.of(specified))).hasSize(5);
        // The Analyst is new and released by itself. The Tester stays the one that people released, which says nothing
        // about criteria, and that is not taken for covered.
        assertThat(agentVersions(specified)).contains("analyst@1.0.0", "tester@1.2.0");
        var version = specifications(specified).get(0);
        assertThat(version.path("approvedBy").asString()).isEqualTo("it");
        assertThat(version.path("coverage").path("criteria"))
                .isNotEmpty()
                .allSatisfy(criterion -> assertThat(criterion.path("state").asString()).isEqualTo("NOT_REPORTED"));
    }

    @Test
    @Order(9)
    void workInFlightFinishesWithTheSameStepsAndNobodyIsPlannedForWhenPlansArrive() throws Exception {
        claude.delayMillis = 3000;
        // Follows simple@2.0.0.
        var item = submit("In flight when plans arrive");
        await().atMost(Duration.ofSeconds(60)).until(() -> !callsFor("In flight when plans arrive").isEmpty());

        copy(ROOT.resolve("config/artifact-types/plan"), install.resolve("config/artifact-types/plan"));
        copy(ROOT.resolve("config/agents/planner"), install.resolve("config/agents/planner"));
        Files.copy(
                ROOT.resolve("config/workflows/planned-1.0.0.yaml"),
                install.resolve("config/workflows/planned-1.0.0.yaml"));
        // As deploy/upgrade.sh does it: the workers finish their runs before the control plane is replaced.
        compose("stop", "agent-worker");
        compose("restart", "control-plane");
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("control-plane"));
        claude.delayMillis = 0;
        compose("start", "agent-worker");
        awaitDone(item, Duration.ofMinutes(8));

        var later = submit("Submitted after plans arrived");
        awaitDone(later, Duration.ofMinutes(8));
        for (var id : List.of(item, later)) {
            assertThat(attempts(List.of(id))).hasSize(5).containsOnly("1");
            assertThat(agentVersions(id)).noneMatch(agent -> agent.startsWith("planner"));
            assertThat(api.get().uri("/work-items/{id}/tasks", id).retrieve().body(JsonNode.class)).isEmpty();
        }
        // No workflow took a step that only stages with tasks have.
        assertThat(run(ROOT, Map.of(), cli, "exec", container("postgres"), "psql", "-U", "asf", "-d", "asf", "-tA", "-c",
                        "select count(*) from dbos.operation_outputs "
                                + "where function_name in ('findTasks', 'startTasks', 'recordTask')")
                .strip()).isEqualTo("0");
    }

    @Test
    @Order(10)
    void workInFlightStaysInTheDefaultProjectAndAProjectCanBeSetUpAfterwards() throws Exception {
        claude.delayMillis = 3000;
        var item = submit("In flight when projects arrive");
        await().atMost(Duration.ofSeconds(60)).until(() -> !callsFor("In flight when projects arrive").isEmpty());

        copy(ROOT.resolve("config/policies/1.1.0"), install.resolve("config/policies/1.1.0"));
        Files.copy(
                ROOT.resolve("config/workflows/standard-1.0.0.yaml"),
                install.resolve("config/workflows/standard-1.0.0.yaml"));
        // As deploy/upgrade.sh does it: the workers finish their runs before the control plane is replaced.
        compose("stop", "agent-worker");
        compose("restart", "control-plane");
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("control-plane"));
        claude.delayMillis = 0;
        compose("start", "agent-worker");
        awaitDone(item, Duration.ofMinutes(8));

        // Everybody sees it, and the policy is the one from before.
        assertThat(project(outsiderToken, item)).isEqualTo("default");
        assertThat(api.get().uri("/policies").retrieve().body(JsonNode.class).path("active").asString())
                .isEqualTo("1.0.0");

        var settings = Map.of(
                "key", "shop",
                "name", "Shop",
                "riskClass", "low",
                "workflow", "simple@1.2.0",
                "repositories", List.of("demo"),
                "members", List.of("it-approver"),
                "approvers", Map.of("code-owner", List.of("it-approver"), "security", List.of("it-approver")));
        assertThat(setUp(settings)).satisfies(answer -> {
            assertThat(answer.get(0)).isEqualTo("400");
            assertThat(answer.get(1)).contains("such as 1.1.0, must be activated first");
        });
        api.post().uri("/policy-activations")
                .header("Authorization", "Bearer " + approverToken)
                .body(Map.of("version", "1.1.0", "against", "1.0.0", "reason", "Projects"))
                .retrieve().toBodilessEntity();
        assertThat(setUp(settings).get(0)).isEqualTo("201");

        var added = submit("Work of the first project");
        awaitDone(added, Duration.ofMinutes(8));
        assertThat(project(approverToken, added)).isEqualTo("shop");
        assertThat(project(outsiderToken, added)).isEqualTo("404");
        // What was there before stays where it was.
        assertThat(project(outsiderToken, item)).isEqualTo("default");
    }

    @Test
    @Order(11)
    void aProjectFromBeforeHasContinuousFlowAndCanStartAnIterationWhenIterationsArrive() throws Exception {
        claude.delayMillis = 3000;
        // Follows simple@1.2.0, which the project chose.
        var item = submit("In flight when iterations arrive");
        await().atMost(Duration.ofSeconds(60)).until(() -> !callsFor("In flight when iterations arrive").isEmpty());

        copy(ROOT.resolve("config/artifact-types/scope-proposal"), install.resolve("config/artifact-types/scope-proposal"));
        copy(ROOT.resolve("config/agents/iteration-planner"), install.resolve("config/agents/iteration-planner"));
        Files.copy(
                ROOT.resolve("config/workflows/standard-1.1.0.yaml"),
                install.resolve("config/workflows/standard-1.1.0.yaml"));
        // As deploy/upgrade.sh does it: the workers finish their runs before the control plane is replaced.
        compose("stop", "agent-worker");
        compose("restart", "control-plane");
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("control-plane"));
        claude.delayMillis = 0;
        compose("start", "agent-worker");
        awaitDone(item, Duration.ofMinutes(8));
        assertThat(attempts(List.of(item))).hasSize(4).containsOnly("1");
        assertThat(agentVersions(item)).noneMatch(agent -> agent.startsWith("iteration-planner"));

        var project = api.get().uri("/projects/shop").retrieve().body(JsonNode.class);
        assertThat(project.path("iterations").path("mode").asString()).isEqualTo("continuous");
        assertThat(api.get().uri("/projects/shop/iterations").retrieve().body(JsonNode.class).path("reason").asString())
                .contains("continuous flow");

        api.put().uri("/projects/shop").body(Map.of(
                        "revision", project.path("revision").asInt(),
                        "name", "Shop",
                        "riskClass", "low",
                        "workflow", "simple@2.0.0",
                        "repositories", List.of("demo"),
                        "members", List.of("it-approver"),
                        "approvers", Map.of("code-owner", List.of("it-approver"), "security", List.of("it-approver")),
                        "iterations", Map.of(
                                "mode", "timeboxed", "weeks", 1, "reviewHours", 10, "agentBudgetUsd", 100,
                                "reviewMinutesPerWorkItem", 60, "costPerWorkItemUsd", 20)))
                .retrieve().toBodilessEntity();
        // The operator owns it, and so approves its specification.
        var requirement = post("/projects/shop/requirements", Map.of(
                        "level", "story", "title", "Greet in the first iteration", "repository", "demo",
                        "criteria", List.of(Map.of("id", "AC-1", "text", "People are greeted"))))
                .path("summary").path("number").asInt();
        var planned = post("/projects/shop/iterations", Map.of("goal", "Greetings"));
        var iteration = "/projects/shop/iterations/" + planned.path("number").asInt();
        api.put().uri(iteration).body(Map.of(
                        "revision", planned.path("revision").asInt(),
                        "goal", "Greetings",
                        "weeks", 1,
                        "capacity", planned.path("capacity"),
                        "commitments", List.of(Map.of("requirement", requirement, "version", 1))))
                .retrieve().toBodilessEntity();
        var started = post(iteration + "/start", Map.of());
        assertThat(started.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(started.path("workflow").asString()).isEqualTo("simple@2.0.0");
        awaitDone(started.path("work").get(0).path("id").asString(), Duration.ofMinutes(8));
        assertThat(post(iteration + "/end", Map.of()).path("report").path("work")).hasSize(1);
    }

    @Test
    @Order(12)
    void workThatThePreviousReleaseFinishedIsInTheFiguresAfterTheUpgrade() throws Exception {
        var done = api.get().uri("/work-items?status=DONE&limit=100").retrieve().body(JsonNode.class).path("items");
        var finished = done.valueStream().map(item -> item.path("id").asString()).toList();
        assertThat(finished).hasSizeGreaterThan(6);
        var merged = finished.getLast();

        // The database as the previous release leaves it, with a pull request that people merged: it did not record
        // whether they had committed to it.
        compose("stop", "control-plane");
        // What came later has to go first: a migration that is missing below an applied one stops the start.
        sql("alter table governance.gate drop column needs_signature");
        sql("alter table governance.gate_decision drop column meaning");
        sql("delete from governance.flyway_schema_history where version = '9'");
        sql("drop table change_delivery.release, change_delivery.release_draft, change_delivery.audit_pack_file, "
                + "change_delivery.deployment");
        sql("drop function change_delivery.refuse_change_of_audit_pack()");
        sql("delete from change_delivery.flyway_schema_history where version in ('10', '11', '12', '13', '14')");
        sql("drop index governance.audit_entry_by_type");
        sql("delete from governance.flyway_schema_history where version = '8'");
        sql("alter table change_delivery.change_set drop column people_committed, drop column seen_head, "
                + "drop column delivered_head");
        // What builds added came after these.
        sql("drop table change_delivery.build_failure_check, change_delivery.build_failure, "
                + "change_delivery.build_diagnosis, change_delivery.watched_branch");
        sql("delete from change_delivery.flyway_schema_history where version in ('5', '6', '7', '8', '9')");
        sql("insert into change_delivery.change_set (work_item_id, run_id, repository, branch, number, url, status, created_at) "
                + "values ('" + merged + "', gen_random_uuid(), 'demo', 'asf/x', 1, 'https://github.test/pull/1', 'MERGED', now())");
        compose("start", "control-plane");
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("control-plane"));

        var figures = api.get().uri("/delivery-figures?days=7").retrieve().body(JsonNode.class);
        assertThat(figures.path("leadTime").path("count").asInt()).isEqualTo(finished.size());
        assertThat(figures.path("leadTime").path("medianSeconds").asLong()).isPositive();
        assertThat(figures.path("cost").path("count").asInt()).isEqualTo(1);
        assertThat(figures.path("acceptance").path("unknown").asInt()).isEqualTo(1);
        assertThat(figures.path("acceptance").path("count").asInt()).isZero();
        assertThat(figures.path("acceptance").path("share").isNull()).isTrue();
        var behind = api.get().uri("/delivery-figures/work-items?figure=lead-time&days=7").retrieve().body(JsonNode.class);
        assertThat(behind.path("items").valueStream().map(item -> item.path("id").asString()))
                .containsExactlyInAnyOrderElementsOf(finished);
    }

    @Test
    @Order(13)
    void versionsAndCanariesOfThePreviousReleaseAreShownWithoutTheTimesThatItDidNotRecord() throws Exception {
        assertThat(api.get().uri("/agents").retrieve().body(JsonNode.class))
                .filteredOn(role -> role.path("role").asString().equals("tester"))
                .singleElement()
                .satisfies(role -> assertThat(role.path("released").asString()).isEqualTo("1.2.0"));
        // The Tester has no suite, so a reason is enough. All work so far was done by the released version.
        var canary = post("/agents/tester/canaries", Map.of(
                        "version", "1.1.0", "repositories", List.of("demo"), "limitUsd", 100, "reason", "Try it"))
                .path("id")
                .asString();
        var tried = submit("Tried by a canary before the upgrade");
        awaitDone(tried, Duration.ofMinutes(8));
        assertThat(agentVersions(tried)).contains("tester@1.1.0");

        // The database as the previous release leaves it.
        compose("stop", "control-plane");
        beforeRunTraces();
        sql("alter table agent_execution.agent_version drop column base_version, drop column published_by, "
                + "drop column publish_reason, drop column approval, drop column decided_by, drop column decided_at, "
                + "drop column decline_reason");
        sql("alter table agent_execution.run drop column ended_at");
        sql("alter table agent_execution.agent_canary drop column ready_at");
        sql("drop index agent_execution.agent_pin_by_version");
        sql("delete from agent_execution.flyway_schema_history where version in ('23', '24')");
        compose("start", "control-plane");
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("control-plane"));

        // Every version counts as from a folder: nobody is named, and nothing waits for a second person.
        var tester = api.get().uri("/agents/tester").retrieve().body(JsonNode.class);
        assertThat(tester.path("released").asString()).isEqualTo("1.2.0");
        assertThat(tester.path("canary").asString()).isEqualTo("1.1.0");
        assertThat(tester.path("versions")).hasSizeGreaterThan(2).allSatisfy(version -> {
            var settings = version.path("settings");
            assertThat(settings.path("base").isNull()).isTrue();
            assertThat(settings.path("publishedBy").isNull()).isTrue();
            assertThat(settings.path("approval").asString()).isEqualTo("NOT_NEEDED");
        });
        assertThat(api.get().uri("/agent-decisions").retrieve().body(JsonNode.class)).isEmpty();

        // The canary is compared, and what has no run time is left out and counted.
        var comparison = api.get().uri("/agents/tester/canaries/{id}/comparison", canary).retrieve().body(JsonNode.class);
        assertThat(comparison.path("tooFew").asBoolean()).isTrue();
        for (var side : List.of(comparison.path("canary"), comparison.path("baseline"))) {
            assertThat(side.path("workItems").asInt()).isPositive();
            assertThat(side.path("cost").path("averageUsd").isNull()).isFalse();
            assertThat(side.path("runTime").path("averageSeconds").isNull()).isTrue();
            assertThat(side.path("runTime").path("untimedRuns").asInt()).isPositive();
        }
        assertThat(comparison.path("baseline").path("version").asString()).isEqualTo("1.2.0");
        assertThat(comparison.path("difference").path("runSeconds").isNull()).isTrue();

        // From now on they are recorded.
        var later = submit("Tried by the canary after the upgrade");
        awaitDone(later, Duration.ofMinutes(8));
        var after = api.get().uri("/agents/tester/canaries/{id}/comparison", canary).retrieve().body(JsonNode.class);
        assertThat(after.path("canary").path("runTime").path("workItems").asInt()).isEqualTo(1);
        assertThat(after.path("canary").path("runTime").path("averageSeconds").isNull()).isFalse();
        api.post().uri("/agents/tester/canaries/{id}/withdraw", canary).body(Map.of("reason", "Seen enough")).retrieve()
                .toBodilessEntity();
    }

    @Test
    @Order(14)
    void runsOfThePreviousReleaseHaveATraceAfterTheUpgradeAndCanBeReplayed() throws Exception {
        var item = submit("Traced after the upgrade");
        awaitDone(item, Duration.ofMinutes(8));
        var run = api.get().uri("/work-items/{id}/usage", item).retrieve().body(JsonNode.class)
                .path("runs").path(0).path("runId").asString();

        compose("stop", "control-plane");
        beforeRunTraces();
        compose("start", "control-plane");
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("control-plane"));

        var trace = api.get().uri("/runs/{id}/trace", run).retrieve().body(JsonNode.class);
        assertThat(trace.path("unknownAttempt")).isEmpty();
        assertThat(trace.path("attempts").path(0).path("startKnown").asBoolean()).isTrue();
        assertThat(trace.path("attempts").path(0).path("steps").valueStream().map(step -> step.path("kind").asString()))
                .contains("MODEL", "ARTIFACT");
        assertThat(trace.path("totals").path("durationMillis").isNull()).isFalse();
        assertThat(trace.path("replayUnavailable").isNull()).isTrue();

        var replay = post("/runs/" + run + "/replays", Map.of()).path("runId").asString();
        await().atMost(Duration.ofMinutes(8)).pollInterval(Duration.ofSeconds(1)).until(() -> api.get()
                .uri("/runs/{id}/trace", replay).retrieve().body(JsonNode.class)
                .path("status").asString().equals("SUCCEEDED"));
    }

    private static final String TOOL_CREDENTIAL = "tool-credential-4d1f8a6b2c9e";

    private static FakeMcpServer toolServer;

    /**
     * Two servers: one with a credential, which needs https and is never reached here, and one without on this
     * machine, which the tool gateway reaches only with the additional compose file.
     */
    @Test
    @Order(15)
    void onlyTheToolGatewayHasTheCredentialsAndItReachesServersOnlyWithTheAdditionalFile() throws Exception {
        toolServer = new FakeMcpServer(InetAddress.getByName("0.0.0.0"));
        toolServer.pages.add(List.of(FakeMcpServer.tool("search", "Searches")));
        var credentials = Files.createDirectories(install.resolve(".asf/tool-credentials"));
        Files.writeString(credentials.resolve("secure"), TOOL_CREDENTIAL + "\n");
        Files.writeString(install.resolve("config/tool-servers.yaml"), """
                asf:
                  tool-servers:
                    open:
                      url: http://host.docker.internal:%d/mcp
                      repositories: [demo]
                      tools: [search]
                    secure:
                      url: https://tools.invalid/mcp
                      credential: bearer
                      repositories: [demo]
                      tools: [search]
                """.formatted(toolServer.port()));
        run(install, Map.of(), "sh", "deploy/prepare.sh");
        Files.writeString(install.resolve("deploy/compose.test.yaml"), Files.readString(
                        install.resolve("deploy/compose.test.yaml"))
                + """
                  tool-gateway:
                    environment:
                      ASF_TOOL_OBSERVATION_INTERVAL: 2s
                    extra_hosts:
                      - "host.docker.internal:host-gateway"
                """.indent(2));
        recreate(List.of());

        await().atMost(Duration.ofMinutes(2)).until(() -> !server("open").path("problem").isNull());
        assertThat(server("open").path("lastContact").isNull()).isTrue();
        var host = run(ROOT, Map.of(), cli, "exec", container("tool-gateway"), "getent", "ahostsv4",
                "host.docker.internal").strip().split("\\s+")[0];
        assertThat(connects(container("tool-gateway"), "1.1.1.1:443")).isFalse();
        assertThat(connects(container("agent-worker"), host + ":" + toolServer.port())).isFalse();
        for (var service : SERVICES) {
            var found = run(ROOT, Map.of(), cli, "exec", container(service), "sh", "-c",
                    "env; grep -rlsF " + TOOL_CREDENTIAL + " /run/asf /etc/asf; true");
            assertThat(found).as(service).doesNotContain(TOOL_CREDENTIAL);
            assertThat(found.contains("/run/asf/tool-credentials/secure")).as(service)
                    .isEqualTo(service.equals("tool-gateway"));
        }

        recreate(List.of("deploy/compose.tool-servers.yaml"));

        await().atMost(Duration.ofMinutes(2)).until(() -> server("open").path("tools").path(0)
                .path("state").asString("").equals("WAITING"));
        assertThat(connects(container("tool-gateway"), host + ":" + toolServer.port())).isTrue();
        assertThat(connects(container("agent-worker"), host + ":" + toolServer.port())).isFalse();
        assertThat(connects(container("agent-worker"), "1.1.1.1:443")).isFalse();
    }

    /** Work of the previous release goes on, and the way back of the notes leaves a factory that works. */
    @Test
    @Order(16)
    void workInFlightFinishesWhenExternalToolsArriveAndTheyCanBeTakenAwayAgain() throws Exception {
        claude.delayMillis = 3000;
        var item = submit("In flight when external tools arrive");
        await().atMost(Duration.ofSeconds(60))
                .until(() -> !callsFor("In flight when external tools arrive").isEmpty());
        compose("stop", "control-plane");
        // The database as the previous release left it; the start adds the tables again.
        beforeExternalTools();
        compose("start", "control-plane");
        awaitDone(item, Duration.ofMinutes(8));
        claude.delayMillis = 0;

        // The way back: withdraw, take the servers out of the settings, and restart without the additional file.
        await().atMost(Duration.ofMinutes(2)).until(() -> server("open").path("tools").path(0)
                .path("state").asString("").equals("WAITING"));
        var digest = server("open").path("tools").path(0).path("present").path("definition").path("digest").asString();
        api.post().uri("/external-tools/open__search/approvals")
                .header("Authorization", "Bearer " + approverToken)
                .body(Map.of("digest", digest, "readOnly", true, "reason", "Reads only"))
                .retrieve().toBodilessEntity();
        api.post().uri("/external-tools/open__search/withdrawals")
                .body(Map.of("reason", "Going back"))
                .retrieve().toBodilessEntity();
        Files.copy(ROOT.resolve("config/tool-servers.yaml"), install.resolve("config/tool-servers.yaml"),
                StandardCopyOption.REPLACE_EXISTING);
        recreate(List.of());

        assertThat(api.get().uri("/external-tools").retrieve().body(JsonNode.class).path("servers")).isEmpty();
        var after = submit("After going back");
        awaitDone(after, Duration.ofMinutes(8));
        assertThat(connects(container("tool-gateway"), "1.1.1.1:443")).isFalse();
        toolServer.close();
    }

    /** The previous release knows nothing of portal versions: to it, one is a version whose file is gone. */
    @Test
    @Order(17)
    void aProjectOnAVersionFromThePortalGoesOnAfterGoingBack() throws Exception {
        var iterations = api.get().uri("/projects/shop/iterations").retrieve().body(JsonNode.class);
        for (var iteration : iterations.path("iterations")) {
            if (iteration.path("status").asString().equals("IN_REVIEW")) {
                var path = "/projects/shop/iterations/" + iteration.path("number").asInt();
                // What is not finished goes back to the backlog.
                var open = api.get().uri(path).retrieve().body(JsonNode.class).path("report").path("open")
                        .valueStream()
                        .map(one -> Map.of("requirement", one.path("requirement").asInt(), "decision", "return"))
                        .toList();
                post(path + "/close", Map.of("decisions", open));
            }
        }
        var base = api.get().uri("/workflow-versions/simple/2.0.0").retrieve().body(JsonNode.class);
        // One round less, which takes nobody's control away.
        for (var stage : base.path("stages")) {
            if (stage.path("rework").isObject()) {
                ((ObjectNode) stage.path("rework")).put("maxRounds", 2);
            }
        }
        api.put().uri("/workflow-drafts/simple").body(Map.of(
                        "base", "simple@2.0.0",
                        "revision", 0,
                        "projects", List.of("shop"),
                        "stages", base.path("stages")))
                .retrieve().toBodilessEntity();
        var version = post("/workflow-drafts/simple/publish", Map.of("revision", 1, "reason", "Fewer rounds"))
                .path("version").asString();
        assertThat(version).isEqualTo("simple@2.0.1000");

        compose("stop", "control-plane");
        // Signatures and releases came after the drafts.
        sql("alter table project_workflow.workflow_stage drop column gate_signature");
        sql("alter table project_workflow.workflow_definition drop column scope_signature, "
                + "drop column release_approvers, drop column release_signature, drop column release_audit_pack");
        sql("delete from project_workflow.flyway_schema_history where version in ('10', '11')");
        sql("alter table project_workflow.project drop column next_workflow_name, "
                + "drop column next_workflow_version, drop column next_workflow_by");
        sql("drop table project_workflow.workflow_draft, project_workflow.workflow_publication");
        sql("delete from project_workflow.flyway_schema_history where version = '9'");
        compose("start", "control-plane");
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("control-plane"));

        var item = submit("On a version from the portal");
        awaitDone(item, Duration.ofMinutes(8));
        assertThat(api.get().uri("/work-items/{id}", item).retrieve().body(JsonNode.class).path("workflow").asString())
                .isEqualTo(version);
    }

    /** What README says about scaling, on a deployment that runs with one. */
    @Test
    @Order(18)
    void twoControlPlanesAnswerAtOneAddressAndWorkGoesOnWhenOneIsLost() throws Exception {
        scaleControlPlanes();

        // No secret, no way to the database, and the only container with published ports.
        assertThat(run(ROOT, Map.of(), cli, "exec", container(PROXY), "env"))
                .doesNotContain("PASSWORD", "ANTHROPIC", "TOKEN", "KEY");
        assertThat(run(ROOT, Map.of(), cli, "inspect", container(PROXY), "--format", "{{range .Mounts}}{{.Source}} {{end}}")
                        .strip())
                .isEqualTo(install.resolve("deploy/haproxy.cfg").toRealPath().toString());
        assertThat(reaches(container(PROXY), "control-plane", 8080)).isTrue();
        assertThat(reaches(container(PROXY), "postgres", 5432)).isFalse();
        assertThat(reaches(container(PROXY), "execution", 8083)).isFalse();
        assertThat(publishedPorts(PROXY)).contains("127.0.0.1:" + apiPort + "->8080");
        assertThat(publishedPorts("control-plane")).doesNotContain("->");

        claude.delayMillis = 3000;
        var items = IntStream.range(0, 4).mapToObj(number -> submit("Lose a control plane " + number)).toList();
        await().atMost(Duration.ofSeconds(60)).until(() -> !callsFor("Lose a control plane").isEmpty());
        var lost = container("control-plane");
        run(ROOT, Map.of(), cli, "update", "--restart=no", lost);
        crash(lost);

        // At once, as the proxy sends a refused connection to the other one.
        for (int i = 0; i < 20; i++) {
            assertThat(api.get().uri("/work-items/{id}", items.getFirst()).retrieve().body(JsonNode.class)
                            .path("id").asString())
                    .isEqualTo(items.getFirst());
        }
        items.forEach(item -> awaitDone(item, Duration.ofMinutes(8)));
        claude.delayMillis = 0;
        assertThat(run(ROOT, Map.of(), cli, "inspect", lost, "--format", "{{.State.Status}}").strip())
                .isEqualTo("exited");
        assertThat(sqlValue("select count(*) from dbos.workflow_status where status in ('PENDING', 'ENQUEUED')"))
                .isEqualTo("0");
    }

    @Test
    @Order(19)
    void anUpgradeStopsAllControlPlanesBeforeTheFirstNewOneStarts() throws Exception {
        scaleControlPlanes();
        var old = lastLine(run(install, Map.of(), "sed", "-n", "s/^ASF_TAG=//p", "deploy/.env"));
        var next = old.equals(NEW) ? OLD : NEW;
        var item = submit("Upgrade two control planes");
        var before = Instant.now();
        var proxy = proxyStarted();

        run(install, Map.of("COMPOSE_PROJECT_NAME", project,
                        "ASF_COMPOSE_FILES", install.resolve("deploy/compose.test.yaml").toString()),
                "sh", "deploy/upgrade.sh", next);

        assertThat(images("control-plane")).hasSize(2).allSatisfy(image -> assertThat(image).endsWith(":" + next));
        assertThat(ready("control-plane")).isTrue();
        assertThat(ready(PROXY)).isTrue();
        assertThat(proxyStarted()).as("the proxy ran on").isEqualTo(proxy);
        var events = run(ROOT, Map.of(), cli, "events", "--stream=false", "--since", before.toString(),
                        "--filter", "label=com.docker.compose.project=" + project,
                        "--format", "{{.TimeNano}} {{.Status}} {{.Image}}")
                .lines().map(line -> line.split(" "))
                // Podman takes several filters on labels as alternatives.
                .filter(event -> event.length == 3 && event[2].contains("/control-plane:")).toList();
        var stopped = events.stream()
                .filter(event -> event[1].equals("died") && event[2].endsWith(":" + old))
                .map(event -> Long.parseLong(event[0])).toList();
        var startedNew = events.stream()
                .filter(event -> event[1].equals("start") && event[2].endsWith(":" + next))
                .map(event -> Long.parseLong(event[0])).toList();
        assertThat(stopped).hasSize(2);
        assertThat(startedNew).hasSize(2);
        assertThat(stopped.stream().max(Long::compare).orElseThrow())
                .isLessThan(startedNew.stream().min(Long::compare).orElseThrow());
        awaitDone(item, Duration.ofMinutes(8));
    }

    /** The commands of README. */
    @Test
    @Order(20)
    void workersScaleBesideTwoControlPlanesAndThereIsAWayBackToOne() throws Exception {
        scaleControlPlanes();
        var proxy = proxyStarted();
        compose("up", "-d", "--no-deps", "--scale", "agent-worker=2", "agent-worker");
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("agent-worker"));
        assertThat(images("agent-worker")).hasSize(2);
        assertThat(images("control-plane")).hasSize(2);
        assertThat(ready("control-plane")).isTrue();
        assertThat(proxyStarted()).isEqualTo(proxy);

        compose("stop", "agent-worker");
        // Also the second worker, which no file names.
        compose("down", "--remove-orphans");
        assertThat(images("control-plane")).isEmpty();
        assertThat(images(PROXY)).isEmpty();
        var file = install.resolve("deploy/.env");
        Files.write(file, Files.readAllLines(file).stream()
                .filter(line -> !line.startsWith("ASF_CONTROL_PLANES=")).toList());
        compose("up", "-d");

        await().atMost(Duration.ofMinutes(5)).pollInterval(Duration.ofSeconds(2)).until(UpgradeIT::allReady);
        assertThat(images("control-plane")).hasSize(1);
        assertThat(images(PROXY)).isEmpty();
        assertThat(publishedPorts("control-plane")).contains("127.0.0.1:" + apiPort + "->8080");
        awaitDone(submit("One control plane again"), Duration.ofMinutes(8));
    }

    @Test
    @Order(21)
    void workThatIsOpenAtAGateIsApprovedWithoutASignatureAfterSignaturesArrive() throws Exception {
        var item = submit("Open at a gate when signatures arrive");
        await().atMost(Duration.ofMinutes(5)).until(() -> api.get().uri("/work-items/{id}/gates", item)
                .retrieve()
                .body(JsonNode.class)
                .valueStream()
                .anyMatch(gate -> gate.path("status").asString().equals("OPEN")));

        for (var file : List.of("standard-1.2.0.yaml", "regulated-1.0.0.yaml")) {
            Files.copy(ROOT.resolve("config/workflows").resolve(file), install.resolve("config/workflows").resolve(file));
        }
        copy(ROOT.resolve("config/artifact-types/release-notes"), install.resolve("config/artifact-types/release-notes"));
        copy(ROOT.resolve("config/agents/release-writer"), install.resolve("config/agents/release-writer"));
        compose("stop", "agent-worker");
        compose("restart", "control-plane");
        await().atMost(Duration.ofMinutes(3)).pollInterval(Duration.ofSeconds(2)).until(() -> ready("control-plane"));
        compose("start", "agent-worker");

        // Approves what is open with tokens and no signature.
        awaitDone(item, Duration.ofMinutes(8));
        var gates = api.get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class);
        assertThat(gates).isNotEmpty();
        for (var gate : gates) {
            assertThat(gate.path("decisions")).isNotEmpty().allSatisfy(
                    decision -> assertThat(decision.path("meaning").isNull()).isTrue());
        }
    }

    private static String proxyStarted() throws Exception {
        return run(ROOT, Map.of(), cli, "inspect", container(PROXY), "--format", "{{.Id}} {{.State.StartedAt}}").strip();
    }

    /** Two of them, also after one was lost. */
    private static void scaleControlPlanes() throws Exception {
        var file = install.resolve("deploy/.env");
        if (!Files.readString(file).contains("ASF_CONTROL_PLANES=2")) {
            Files.writeString(file, "ASF_CONTROL_PLANES=2\n", java.nio.file.StandardOpenOption.APPEND);
        }
        compose("up", "-d");
        await().atMost(Duration.ofMinutes(5)).pollInterval(Duration.ofSeconds(2)).until(() -> allReady() && ready(PROXY));
        assertThat(images("control-plane")).hasSize(2);
    }

    /** From a container without bash. */
    private static boolean reaches(String container, String host, int port) throws Exception {
        return new ProcessBuilder(cli, "exec", container, "nc", "-z", "-w", "3", host, "" + port)
                        .redirectErrorStream(true)
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .start()
                        .waitFor()
                == 0;
    }

    private static String publishedPorts(String service) throws Exception {
        return run(ROOT, Map.of(), cli, "ps", "--filter", "label=com.docker.compose.project=" + project,
                "--filter", "label=com.docker.compose.service=" + service, "--format", "{{.Ports}}");
    }

    private static String sqlValue(String query) throws Exception {
        return run(ROOT, Map.of(), cli, "exec", container("postgres"), "psql", "-U", "asf", "-d", "asf", "-tA", "-c", query)
                .strip();
    }

    private static JsonNode server(String name) {
        return api.get().uri("/external-tools").retrieve().body(JsonNode.class).path("servers")
                .valueStream()
                .filter(server -> server.path("name").asString().equals(name))
                .findFirst()
                .orElseThrow();
    }

    /** Replaces all processes, as a change of the settings and of the compose files needs. */
    private static void recreate(List<String> further) throws Exception {
        for (var service : List.of("agent-worker", "tool-gateway", "llm-gateway", "execution", "control-plane")) {
            for (var name : run(ROOT, Map.of(), cli, "ps", "-a", "--filter", "label=com.docker.compose.project=" + project,
                            "--filter", "label=com.docker.compose.service=" + service, "--format", "{{.Names}}")
                    .lines().filter(line -> !line.isBlank()).toList()) {
                run(ROOT, Map.of(), cli, "rm", "--force", name);
            }
        }
        var files = Stream.concat(Stream.of("deploy/compose.test.yaml"), further.stream())
                .map(file -> install.resolve(file).toString())
                .collect(Collectors.joining(":"));
        run(install, Map.of("COMPOSE_PROJECT_NAME", project, "ASF_COMPOSE_FILES", files),
                COMPOSE_LIMIT, "sh", "deploy/compose.sh", "up", "-d");
        await().atMost(Duration.ofMinutes(5)).pollInterval(Duration.ofSeconds(2)).until(UpgradeIT::allReady);
    }

    /** The database without what came with the traces and replays of runs, which the next start adds and fills. */
    private static void beforeRunTraces() throws Exception {
        // What came later has to go first: a migration that is missing below an applied one stops the start.
        beforeExternalTools();
        // Replays of the time after would name columns that the previous release does not have.
        sql("delete from agent_execution.run_attempt where run_id in "
                + "(select id from agent_execution.run where replay_of is not null)");
        sql("delete from agent_execution.run where replay_of is not null");
        sql("drop table agent_execution.run_attempt");
        sql("alter table agent_execution.model_call drop column attempt, drop column shortened");
        sql("drop index agent_execution.run_by_request");
        sql("alter table agent_execution.run drop column replay_of, drop column requested_by, "
                + "drop column start_three_way");
        sql("delete from agent_execution.flyway_schema_history where version in ('25', '26')");
        sql("drop index knowledge.artifact_by_run");
        sql("delete from knowledge.flyway_schema_history where version = '3'");
    }

    /** The database without the tables of external tools, which the next start adds. */
    private static void beforeExternalTools() throws Exception {
        sql("drop table agent_execution.external_tool, agent_execution.external_tool_definition, "
                + "agent_execution.tool_server");
        sql("delete from agent_execution.flyway_schema_history where version = '27'");
    }

    private static void sql(String statement) throws Exception {
        run(ROOT, Map.of(), cli, "exec", container("postgres"), "psql", "-U", "asf", "-d", "asf", "-v", "ON_ERROR_STOP=1",
                "-c", statement);
    }

    private static JsonNode post(String path, Object body) {
        return api.post().uri(path).body(body).retrieve().body(JsonNode.class);
    }

    private static List<String> setUp(Map<String, Object> project) {
        return api.post().uri("/projects").body(project).exchange((_, response) -> List.of(
                String.valueOf(response.getStatusCode().value()),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    /** That of a work item, or the status of the answer if it is none. */
    private static String project(String token, String item) {
        return api.get().uri("/work-items/{id}", item)
                .header("Authorization", "Bearer " + token)
                .exchange((_, response) -> response.getStatusCode().value() == 200
                        ? response.bodyTo(JsonNode.class).path("project").asString()
                        : String.valueOf(response.getStatusCode().value()));
    }

    private static JsonNode specifications(String item) {
        return api.get().uri("/work-items/{id}/specifications", item).retrieve().body(JsonNode.class);
    }

    private static List<String> testsRequest() {
        return api.post()
                .uri("/test-generations")
                .body(Map.of("repository", "demo", "path", "."))
                .exchange((_, response) -> List.of(
                        String.valueOf(response.getStatusCode().value()),
                        new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    /** The status and body of a request for a review of a pull request of the repository without pull requests. */
    private static List<String> reviewRequest() {
        return api.post()
                .uri("/pull-request-reviews")
                .body(Map.of("repository", "demo", "pullRequest", 1))
                .exchange((_, response) -> List.of(
                        String.valueOf(response.getStatusCode().value()),
                        new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    /**
     * Ends the process of a container as a crash would. Podman restarts only a container whose process ended by
     * itself, not one that "podman kill" ended, so the process is killed from outside.
     */
    private static void crash(String container) throws Exception {
        var pid = run(ROOT, Map.of(), cli, "inspect", container, "--format", "{{.State.Pid}}").strip();
        run(ROOT, Map.of(), "kill", "-9", pid);
    }

    /**
     * Writes the state, events and logs of the containers to {@code target/upgrade-containers.log} before they are
     * removed, so that a failed run in CI can be read from its uploaded logs. Never fails.
     */
    private static void dumpContainers() {
        var dump = new StringBuilder();
        var filter = "label=com.docker.compose.project=" + project;
        dump.append(capture(cli, "version"));
        dump.append(capture(cli, "ps", "-a", "--filter", filter,
                "--format", "{{.Names}} | {{.Image}} | {{.Status}} | restarts {{.Restarts}}"));
        dump.append(capture(cli, "events", "--since", started.toString(), "--until", Instant.now().toString(),
                "--filter", filter, "--format", "{{.Time}} {{.Type}} {{.Status}} {{.Name}}"));
        var names = capture(cli, "ps", "-a", "--filter", filter, "--format", "{{.Names}}").lines()
                .filter(line -> !line.isBlank() && !line.startsWith("$ ") && !line.startsWith("[exit")).toList();
        for (var name : names) {
            dump.append(capture(cli, "inspect", name, "--format",
                    "State {{json .State}} RestartPolicy {{json .HostConfig.RestartPolicy}} RestartCount {{.RestartCount}}"));
            dump.append(capture(cli, "logs", "--tail", "300", name));
        }
        // Sandboxes that are left over: what they are, and which runs the factory knows them by.
        dump.append(capture(cli, "ps", "-a", "--filter", "name=^asf-[0-9a-f]{8}-",
                "--format", "{{.Names}} | {{.Image}} | {{.Status}} | {{.CreatedAt}}"));
        dump.append(capture(cli, "exec", project + "_postgres_1", "sh", "-c",
                "psql -U \"$POSTGRES_USER\" -d \"${POSTGRES_DB:-$POSTGRES_USER}\" -c \""
                        + "select r.id, r.stage, r.status, r.attempt, s.attempt as removal_of, s.due_at "
                        + "from agent_execution.run r left join agent_execution.sandbox_removal s on s.run_id = r.id\""));
        // Who holds the published ports, and why a container that Podman failed to restart does not start.
        dump.append(capture("ss", "-ltnp"));
        for (var name : names) {
            var status = capture(cli, "inspect", name, "--format", "{{.State.Status}}");
            if (!status.contains("\nrunning\n")) {
                dump.append(capture(cli, "--log-level", "debug", "start", name));
            }
        }
        try {
            var file = ROOT.resolve("asf-e2e-tests/target/upgrade-containers.log");
            Files.createDirectories(file.getParent());
            Files.writeString(file, dump);
        } catch (IOException e) {
            System.err.println("Could not write the dump of the containers: " + e);
        }
    }

    /** The command, its output and its exit code, or why it could not run. */
    private static String capture(String... command) {
        var text = new StringBuilder("$ ").append(String.join(" ", command)).append('\n');
        try {
            var process = new ProcessBuilder(command).directory(ROOT.toFile()).redirectErrorStream(true).start();
            text.append(new String(process.getInputStream().readAllBytes()));
            text.append("[exit ").append(process.waitFor()).append("]\n\n");
        } catch (IOException e) {
            text.append("[could not run: ").append(e).append("]\n\n");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            text.append("[interrupted]\n\n");
        }
        return text.toString();
    }

    /** What each process holds and reaches, from the containers themselves. */
    private static void assertSeparation() throws Exception {
        var worker = container("agent-worker");
        var workerEnvironment = run(ROOT, Map.of(), cli, "exec", worker, "env");
        var workerFiles = run(ROOT, Map.of(), cli, "exec", worker, "find", "/run/asf", "-type", "f");
        assertThat(workerFiles).contains("agent-worker.key").doesNotContain("control-plane.key", "llm-gateway.key",
                "tool-gateway.key", "users.yaml", "github-app.pem");
        assertThat(workerEnvironment).doesNotContain("ANTHROPIC", "ASF_DB_PASSWORD", "POSTGRES", "DOCKER_HOST");
        assertThat(run(ROOT, Map.of(), cli, "exec", worker, "sh", "-c", "ls /var/run/docker.sock 2>&1; true"))
                .contains("No such file");

        // Credentials for the model: the LLM gateway only.
        for (var service : List.of("control-plane", "tool-gateway", "execution")) {
            assertThat(run(ROOT, Map.of(), cli, "exec", container(service), "env")).as(service).doesNotContain("ANTHROPIC");
        }
        assertThat(run(ROOT, Map.of(), cli, "exec", container("llm-gateway"), "env")).contains("ANTHROPIC_API_KEY");
        // The database password, API users and the container socket: the control plane and execution only.
        assertThat(run(ROOT, Map.of(), cli, "exec", container("control-plane"), "env")).contains("ASF_DB_PASSWORD");
        for (var service : List.of("llm-gateway", "tool-gateway", "execution")) {
            assertThat(run(ROOT, Map.of(), cli, "exec", container(service), "env")).as(service)
                    .doesNotContain("ASF_DB_PASSWORD");
            assertThat(run(ROOT, Map.of(), cli, "exec", container(service), "find", "/run/asf", "-type", "f"))
                    .as(service).doesNotContain("users.yaml");
        }
        assertThat(run(ROOT, Map.of(), cli, "exec", container("execution"), "sh", "-c", "ls /var/run/docker.sock"))
                .contains("docker.sock");
        for (var service : List.of("control-plane", "llm-gateway", "tool-gateway", "agent-worker")) {
            assertThat(run(ROOT, Map.of(), cli, "exec", container(service), "sh", "-c", "ls /var/run/docker.sock 2>&1; true"))
                    .as(service).contains("No such file");
        }
        // Each process holds no private key but its own.
        for (var service : List.of("control-plane", "llm-gateway", "tool-gateway", "agent-worker")) {
            var keys = run(ROOT, Map.of(), cli, "exec", container(service), "find", "/run/asf", "-name", "*.key");
            assertThat(keys.strip().lines().toList()).as(service).containsExactly("/run/asf/" + service + ".key");
        }
        assertThat(run(ROOT, Map.of(), cli, "exec", container("execution"), "find", "/run/asf", "-name", "*.key").strip())
                .isEmpty();

        // From a worker: no database, no execution process and no internet; the processes it needs answer.
        for (var target : List.of("postgres:5432", "execution:8083", "1.1.1.1:443", "8.8.8.8:53")) {
            assertThat(connects(worker, target)).as("worker to " + target).isFalse();
        }
        for (var target : List.of("control-plane:8080", "llm-gateway:8081", "tool-gateway:8082")) {
            assertThat(connects(worker, target)).as("worker to " + target).isTrue();
        }
        // The tool gateway and the LLM gateway do not reach the database either; the LLM gateway not execution.
        assertThat(connects(container("tool-gateway"), "postgres:5432")).isFalse();
        assertThat(connects(container("llm-gateway"), "postgres:5432")).isFalse();
        assertThat(connects(container("llm-gateway"), "execution:8083")).isFalse();
        // Nobody reaches the internet but the three that need it; the tool gateway cannot.
        assertThat(connects(container("tool-gateway"), "1.1.1.1:443")).isFalse();
        assertThat(connects(container("control-plane"), "postgres:5432")).isTrue();
        assertThat(connects(container("control-plane"), "execution:8083")).isTrue();
        assertThat(connects(container("tool-gateway"), "execution:8083")).isTrue();

        // Only the API is published, and on this machine only.
        for (var service : SERVICES) {
            var ports = run(ROOT, Map.of(), cli, "ps", "--filter", "name=^" + container(service) + "$", "--format", "{{.Ports}}");
            if (service.equals("control-plane")) {
                assertThat(ports).contains("127.0.0.1:" + apiPort + "->8080");
            } else {
                // Ports that a container exposes only show as "8083/tcp"; a published one has an arrow.
                assertThat(ports).as(service).doesNotContain("->");
            }
        }
        assertThat(run(ROOT, Map.of(), cli, "ps", "--filter", "label=com.docker.compose.project=" + project,
                        "--filter", "name=postgres", "--format", "{{.Ports}}")).doesNotContain("->");
    }

    /** The token comes last; the script tells where it went on the same stream before. */
    private static String lastLine(String output) {
        return output.strip().lines().reduce((_, last) -> last).orElseThrow().strip();
    }

    private static boolean connects(String container, String target) throws Exception {
        var host = target.substring(0, target.indexOf(':'));
        var port = target.substring(target.indexOf(':') + 1);
        var process = new ProcessBuilder(cli, "exec", container, "bash", "-c",
                "timeout 5 bash -c 'exec 3<>/dev/tcp/" + host + "/" + port + "'")
                .redirectErrorStream(true)
                .start();
        process.getInputStream().readAllBytes();
        return process.waitFor() == 0;
    }

    // --- the deployment

    private static String submit(String text) {
        return api.post().uri("/intents").body(Map.of("repository", "demo", "text", text))
                .retrieve().body(JsonNode.class).path("id").asString();
    }

    private static void awaitDone(String id, Duration limit) {
        // The API is down for a while when the control plane is replaced.
        await().atMost(limit).pollInterval(Duration.ofSeconds(1)).ignoreExceptionsInstanceOf(RuntimeException.class).until(() -> {
            var item = api.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class);
            var status = item.path("status").asString();
            if (status.equals("AWAITING_APPROVAL")) {
                approve(id);
            }
            return status.equals("DONE");
        });
    }

    private static void approve(String id) {
        var gates = api.get().uri("/work-items/{id}/gates", id).retrieve().body(JsonNode.class);
        for (var gate : gates) {
            if (gate.path("status").asString().equals("OPEN")) {
                for (var role : gate.path("missingRoles")) {
                    var body = new HashMap<String, String>();
                    body.put("role", role.asString());
                    body.put("change", gate.path("change").asString());
                    body.put("comment", null);
                    api.post().uri("/gates/{id}/approve", gate.path("id").asString())
                            // Whoever submitted the work decides about its specification, and about nothing else.
                            .header("Authorization", "Bearer "
                                    + (role.asString().equals("requester") ? operatorToken : approverToken))
                            .body(body)
                            .retrieve().toBodilessEntity();
                }
            }
        }
    }

    private static List<JsonNode> callsFor(String text) {
        return claude.requests.stream().filter(r -> r.path("messages").toString().contains(text)).toList();
    }

    /** The attempt of every run of the work items, as the database holds it. */
    private static List<String> attempts(List<String> items) throws Exception {
        var ids = String.join("','", items);
        var output = run(ROOT, Map.of(), cli, "exec", container("postgres"), "psql", "-U", "asf", "-d", "asf", "-tA", "-c",
                "select attempt from agent_execution.run where work_item_id::text in ('" + ids + "')");
        return output.strip().lines().toList();
    }

    /** The sandbox has a kernel of its own, and the processes of the factory and its database have the usual runtime. */
    private static void assertIsolated(String sandbox) throws Exception {
        var host = run(ROOT, Map.of(), cli, "info", "--format", "{{.Host.Kernel}}").strip();
        var own = run(ROOT, Map.of(), cli, "exec", sandbox, "cat", "/proc/sys/kernel/osrelease").strip();
        assertThat(own).isNotEmpty().isNotEqualTo(host);
        for (var service : Stream.concat(Stream.of("postgres"), Stream.of(SERVICES)).toList()) {
            assertThat(run(ROOT, Map.of(), cli, "inspect", "--format", "{{.OCIRuntime}}", container(service)).strip())
                    .as(service)
                    .doesNotContain("runsc");
        }
    }

    private static String awaitSandbox() {
        return await().atMost(Duration.ofSeconds(120)).pollInterval(Duration.ofSeconds(1))
                .until(() -> sandboxes().stream().findFirst(), java.util.Optional::isPresent).get();
    }

    /**
     * The sandboxes of the runs of this deployment. Other tests use the same container tool, and may have left
     * theirs behind, so a test counts and removes only these.
     */
    private static List<String> sandboxes() throws Exception {
        var runs = run(ROOT, Map.of(), cli, "exec", container("postgres"), "psql", "-U", "asf", "-d", "asf", "-tA", "-c",
                "select 'asf-' || id || '-' from agent_execution.run").strip().lines().toList();
        return run(ROOT, Map.of(), cli, "ps", "--filter", "name=^asf-[0-9a-f]{8}-", "--format", "{{.Names}}")
                .lines().filter(name -> runs.stream().anyMatch(run -> !run.isBlank() && name.startsWith(run))).sorted()
                .toList();
    }

    private static List<String> images(String service) throws Exception {
        return run(ROOT, Map.of(), cli, "ps", "-a", "--filter", "label=com.docker.compose.project=" + project,
                        "--filter", "label=com.docker.compose.service=" + service, "--format", "{{.Image}}")
                .lines().filter(line -> !line.isBlank()).toList();
    }

    private static boolean ready(String service) throws Exception {
        var statuses = run(ROOT, Map.of(), cli, "ps", "--filter", "label=com.docker.compose.project=" + project,
                "--filter", "label=com.docker.compose.service=" + service, "--format", "{{.Status}}").strip();
        return !statuses.isEmpty() && statuses.lines().allMatch(line -> line.contains("(healthy)"));
    }

    private static boolean allReady() throws Exception {
        for (var service : Stream.concat(Stream.of("postgres"), Stream.of(SERVICES)).toList()) {
            if (!ready(service)) {
                return false;
            }
        }
        return true;
    }

    private static String container(String service) throws Exception {
        return run(ROOT, Map.of(), cli, "ps", "--filter", "label=com.docker.compose.project=" + project,
                        "--filter", "label=com.docker.compose.service=" + service, "--format", "{{.Names}}")
                .lines().filter(line -> !line.isBlank()).findFirst().orElseThrow();
    }

    private static void compose(String... arguments) throws Exception {
        var command = new ArrayList<>(List.of("sh", "deploy/compose.sh"));
        command.addAll(List.of(arguments));
        run(install, Map.of("COMPOSE_PROJECT_NAME", project,
                        "ASF_COMPOSE_FILES", install.resolve("deploy/compose.test.yaml").toString()),
                COMPOSE_LIMIT, command.toArray(String[]::new));
    }

    private static String run(Path directory, Map<String, String> environment, String... command) throws Exception {
        return run(directory, environment, COMMAND_LIMIT, command);
    }

    /** The output of the command, which fails if it does not end within the limit. */
    private static String run(Path directory, Map<String, String> environment, Duration limit, String... command)
            throws Exception {
        // To a file: a pipe stays open, and reading it waits, as long as any process that the command started lives.
        var log = Files.createTempFile("asf-command-", ".log");
        try {
            var builder = new ProcessBuilder(command).directory(directory.toFile())
                    .redirectErrorStream(true)
                    .redirectOutput(log.toFile());
            builder.environment().putAll(environment);
            var process = builder.start();
            var ended = process.waitFor(limit.toSeconds(), TimeUnit.SECONDS);
            if (!ended) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly().waitFor();
            }
            var output = new String(Files.readAllBytes(log));
            if (!ended || process.exitValue() != 0) {
                throw new IllegalStateException(String.join(" ", command)
                        + (ended ? " ended with " + process.exitValue() : " did not end within " + limit)
                        + ":\n" + output);
            }
            return output;
        } finally {
            Files.delete(log);
        }
    }

    private static int freePort() throws IOException {
        try (var socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static void copy(Path from, Path to) throws IOException {
        try (var paths = Files.walk(from)) {
            for (var path : paths.toList()) {
                var target = to.resolve(from.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(path, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                }
            }
        }
    }

    private static void deleteTree(Path path) throws IOException {
        if (Files.exists(path)) {
            try (var paths = Files.walk(path)) {
                for (var each : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    each.toFile().setWritable(true);
                    Files.delete(each);
                }
            }
        }
    }
}
