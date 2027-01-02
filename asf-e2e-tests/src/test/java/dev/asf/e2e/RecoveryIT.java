package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/**
 * Kills processes and freezes workers at random while intents are delivered, then checks what must hold
 * whatever happened. Run with the Maven profile {@code recovery}. The system properties
 * {@code asf.recovery.intents} and {@code asf.recovery.seed} set the number of intents and repeat a sequence
 * of faults.
 */
class RecoveryIT {

    /** What may be killed. A worker is named by its number. */
    private record Victim(Service service, int number) {}

    private static final List<Victim> VICTIMS = List.of(
            new Victim(Service.CONTROL_PLANE, 0),
            new Victim(Service.WORKER, 0),
            new Victim(Service.WORKER, 1),
            new Victim(Service.TOOL_GATEWAY, 0),
            new Victim(Service.EXECUTION, 0));

    private static final String EXHAUSTED = "stopped responding on all 3 attempts";

    /** The same for the checks of a stage, which run in the control plane: its kills use up their attempts too. */
    private static final String CHECKS_EXHAUSTED = "could not be verified: The checks did not finish after 3 attempts";

    /**
     * The least share of the intents that must be delivered in spite of the faults. With it, a change that costs runs
     * their attempts for no good reason fails this test, which the invariants alone allow.
     */
    private static final double MIN_DELIVERED = 0.7;

    @TempDir
    Path repositories;

    /** "Answer lost": the process stops while it starts an action, which is then not started again. */
    @Test
    void anActionWhoseStartIsCutShortIsNotStartedAgain() throws Exception {
        try (var incidents = new Incidents(Files.createDirectory(repositories.resolve("incidents")))) {
            var id = incidents.alert();
            var held = new java.util.concurrent.CountDownLatch(1);
            incidents.factory.github().heldDispatch = held;
            incidents.approve(id);
            await().atMost(Duration.ofSeconds(60)).until(() -> !incidents.factory.github().dispatched.isEmpty());

            incidents.factory.kill(Service.CONTROL_PLANE);
            incidents.factory.github().heldDispatch = null;
            held.countDown();
            incidents.factory.start(Service.CONTROL_PLANE);

            incidents.awaitIncident(
                    id, incident -> incident.path("execution").path("state").asString("").equals("UNKNOWN"));
            assertThat(incidents.factory.github().dispatched).hasSize(1);
        }
    }

    @Test
    void noKillLosesOrRepeatsWork() throws Exception {
        var intents = Integer.getInteger("asf.recovery.intents", 100);
        var seed = Long.getLong("asf.recovery.seed", new Random().nextLong());
        log("%d intents, seed %d".formatted(intents, seed));
        var random = new Random(seed);
        var before = sandboxes(Factory.containerCli());

        // A lease long enough for a restarted control plane to hear from a worker again.
        try (var claude = new FakeClaude();
                var factory = factory(claude, "10s")) {
            try {
                // Slow enough for faults to hit runs that are under way, and for the attempt that replaces a
                // frozen one to be still at work when the frozen worker goes on.
                claude.delayMillis = 4000;
                factory.start();
                var http = factory.api();
                var items = new LinkedHashMap<String, String>();
                for (int i = 0; i < intents; i++) {
                    var marker = "intent-%03d".formatted(i);
                    items.put(submit(http, "Recovery intent " + marker), marker);
                }

                var faults = disturbWhileUnfinished(factory, http, items, random, deadline(intents));
                log("%d faults".formatted(faults));

                var ended = await().atMost(Duration.ofMinutes(3))
                        .pollInterval(Duration.ofSeconds(1))
                        .until(
                                () -> workItems(http, items),
                                all -> all.values().stream().allMatch(RecoveryIT::atRest));
                // What waits for people is approved once the faults are over.
                ended = approveAndAwaitEnd(factory, http, items);
                assertThat(faults).as("too few faults to prove anything").isGreaterThanOrEqualTo(3);
                check(factory, http, items, ended, before, seed);
            } finally {
                removeNewSandboxes(factory, before);
            }
        }
    }

    /**
     * The one case that random faults hardly ever hit: a worker reports on a run that has passed to another
     * attempt, before that attempt has used a tool. The report must be ignored, or the run ends without the
     * change that the replacing attempt has yet to make.
     */
    @Test
    void aReplacedAttemptCannotFinishTheRun() throws Exception {
        var before = sandboxes(Factory.containerCli());
        var lastAnswer = new CompletableFuture<Void>();
        var replacement = new CompletableFuture<Void>();
        var lastAnswerAsked = new CompletableFuture<Void>();
        var replacementAsked = new CompletableFuture<Void>();
        var firstCalls = new AtomicInteger();

        try (var claude = new FakeClaude();
                var factory = factory(claude, "5s")) {
            // Holds back the Coder's last answer of the first attempt, and the first answer of the second.
            claude.gate = request -> {
                if (request.path("system").asString().contains("You are the Coder agent")) {
                    if (request.path("messages").size() > 1 && lastAnswerAsked.complete(null)) {
                        return lastAnswer;
                    }
                    if (request.path("messages").size() == 1 && firstCalls.incrementAndGet() == 2) {
                        replacementAsked.complete(null);
                        return replacement;
                    }
                }
                return CompletableFuture.completedFuture(null);
            };
            try {
                factory.start();
                var http = factory.api();
                var id = submit(http, "Recovery intent intent-000");
                lastAnswerAsked.get(60, TimeUnit.SECONDS);
                var runId = query(factory, "select id::text from agent_execution.run").getFirst();
                var claim = "Run " + runId + " attempt 1: ";
                var worker = logged(workerLog(0), claim) ? 0 : 1;

                factory.freeze(Service.WORKER, worker);
                lastAnswer.complete(null);
                replacementAsked.get(60, TimeUnit.SECONDS);
                factory.resume(Service.WORKER, worker);
                // The old attempt has reported, or has noticed that the run is no longer its own.
                await().atMost(Duration.ofSeconds(30))
                        .until(() -> Files.readAllLines(workerLog(worker)).stream()
                                .filter(line -> line.contains(claim))
                                .count() > 1);
                replacement.complete(null);

                await().atMost(Duration.ofSeconds(60))
                        .until(() -> workItems(http, Map.of(id, "")).get(id), RecoveryIT::atRest);
                var item = approveAndAwaitEnd(factory, http, Map.of(id, "")).get(id);
                assertThat(item.path("status").asString()).isEqualTo("DONE");
                var patch = http.get().uri("/work-items/{id}/changes", id).retrieve().body(String.class);
                assertThat(patch).as("4: the change of intent-000").contains("+intent-000");

                // The calls that were answered before the worker froze are in the transcript of the first
                // attempt, those of the replacing attempt in its own.
                var mapper = new tools.jackson.databind.json.JsonMapper();
                var attempts = new java.util.concurrent.atomic.AtomicReference<JsonNode>();
                await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
                    var transcript = mapper.readTree(
                            http.get().uri("/runs/{id}/transcript", runId).retrieve().body(String.class));
                    assertThat(transcript.path("attempts").size()).isGreaterThanOrEqualTo(2);
                    attempts.set(transcript.path("attempts"));
                });
                var first = attempts.get().get(0);
                var second = attempts.get().get(1);
                assertThat(first.path("attempt").asInt()).isEqualTo(1);
                assertThat(second.path("attempt").asInt()).isEqualTo(2);
                assertThat(first.path("entries").size()).isGreaterThanOrEqualTo(2);
                assertThat(first.path("entries").get(0).path("firstTurn").asInt()).isZero();
                assertThat(second.path("entries").get(0).path("firstTurn").asInt()).isZero();
                assertThat(second.path("entries").get(0).path("content").path("system").asString())
                        .contains("You are the Coder agent");
            } finally {
                lastAnswer.complete(null);
                replacement.complete(null);
                removeNewSandboxes(factory, before);
            }
        }
    }

    @Test
    void killingTheWorkerEndsItsModelCall() throws Exception {
        var before = sandboxes(Factory.containerCli());

        try (var claude = new FakeClaude();
                var factory = factory(claude, "5s")) {
            try {
                var hold = claude.holdOpen("Recovery intent intent-000");
                factory.start();
                submit(factory.api(), "Recovery intent intent-000");
                hold.held.get(60, TimeUnit.SECONDS);

                // Both, as either may hold the call.
                factory.kill(Service.WORKER, 0);
                factory.kill(Service.WORKER, 1);

                hold.abandoned.get(30, TimeUnit.SECONDS);
            } finally {
                removeNewSandboxes(factory, before);
            }
        }
    }

    /** Killed once while two tasks run and once while Git merges the second one, the factory merges each task once. */
    @Test
    void killsWhileTasksRunAndWhileOneIsMergedStillMergeEveryTaskOnce() throws Exception {
        var before = sandboxes(Factory.containerCli());
        var bothRun = new CompletableFuture<Void>();
        var goOn = new CompletableFuture<Void>();
        var running = java.util.concurrent.ConcurrentHashMap.<String>newKeySet();

        try (var claude = new FakeClaude();
                var factory = new Factory(
                                claude.url(), repositories, DemoRepository::createIn, "test-key",
                                Map.of(Service.CONTROL_PLANE, Map.of(
                                        "ASF_RUN_LEASE", "10s",
                                        "ASF_MERGE_LEASE", "10s",
                                        "ASF_WORKFLOWS_DIR", Factory.shippedWorkflows().toString(),
                                        "ASF_WORKFLOW", "planned")))
                        .workers(2)) {
            claude.gate = request -> {
                var task = request.path("messages").path(0).toString();
                for (var id : List.of("T1", "T2")) {
                    if (task.contains("Your task: " + id + ":") && request.path("messages").size() > 1) {
                        running.add(id);
                        if (running.size() == 2) {
                            bothRun.complete(null);
                        }
                        return goOn;
                    }
                }
                return CompletableFuture.completedFuture(null);
            };
            try {
                factory.start();
                var http = factory.api();
                var id = submit(http, "Greet people in three parts");
                await().atMost(Duration.ofSeconds(90)).until(() -> factory.approve(id));
                bothRun.get(120, TimeUnit.SECONDS);

                factory.kill(Service.CONTROL_PLANE);
                goOn.complete(null);
                factory.start(Service.CONTROL_PLANE);

                // The first merge takes the change as it is. The second one needs Git, and so a sandbox.
                var merge = await().atMost(Duration.ofSeconds(120)).pollInterval(Duration.ofMillis(20))
                        .until(() -> query(factory, """
                                select id::text from agent_execution.task_merge
                                where status = 'PENDING' and attempt = 1
                                and exists (select 1 from agent_execution.task_merge where status = 'MERGED')"""),
                                found -> !found.isEmpty())
                        .getFirst();
                factory.kill(Service.CONTROL_PLANE);
                assertThat(query(factory, "select status from agent_execution.task_merge where id = '" + merge + "'"))
                        .as("the kill came too late to interrupt the merge")
                        .containsExactly("PENDING");
                factory.start(Service.CONTROL_PLANE);

                var ended = approveAndAwaitEnd(factory, http, Map.of(id, ""));
                assertThat(ended.get(id).path("status").asString()).isEqualTo("DONE");
                assertThat(query(factory, "select task || ' ' || status from agent_execution.task_merge order by task"))
                        .containsExactly("T1 MERGED", "T2 MERGED", "T3 MERGED");
                assertThat(query(factory, "select attempt from agent_execution.task_merge where id = '" + merge + "'"))
                        .containsExactly("2");
                assertThat(query(factory, "select task from agent_execution.run where task is not null order by task"))
                        .containsExactly("T1", "T2", "T3");
                assertThat(query(factory, """
                                select version::text from knowledge.artifact
                                where stage = 'implement' and type = 'change-set' order by version"""))
                        .containsExactly("1", "2", "3");
                assertThat(http.get().uri("/work-items/{id}/changes", id).retrieve().body(String.class))
                        .contains("+from T1", "+from T2", "+from T3");
                // The sandbox of the merge that was interrupted too.
                await().atMost(Duration.ofMinutes(3)).until(() -> newSandboxes(factory.cli(), before).isEmpty());
            } finally {
                goOn.complete(null);
                removeNewSandboxes(factory, before);
            }
        }
    }

    /** Killed while the work items are being stored and again right after that, it starts each slice once. */
    @Test
    void killsWhileAnIterationStartsGiveEverySliceOneWorkItem() throws Exception {
        var before = sandboxes(Factory.containerCli());
        try (var claude = new FakeClaude();
                var factory = new Factory(
                        claude.url(), repositories, DemoRepository::createIn, "test-key",
                        Map.of(Service.CONTROL_PLANE, Map.of(
                                "ASF_RUN_LEASE", "10s",
                                "ASF_WORKFLOWS_DIR", Factory.shippedWorkflows().toString())))) {
            try {
                factory.start();
                factory.api().post().uri("/projects").body(Planned.iteratingFreely("shop", List.of("demo")))
                        .retrieve().toBodilessEntity();
                var shop = new Planned(factory, "shop");
                var versions = new LinkedHashMap<Integer, Integer>();
                for (int i = 1; i <= 3; i++) {
                    var story = new LinkedHashMap<>(Planned.story("Recovery intent " + i, "AC-1", "AC-2"));
                    story.put("repository", "demo");
                    var number = shop.write(story);
                    shop.split(number, List.of(
                            Planned.slice("S1", "Recovery intent one of " + number, List.of("AC-1")),
                            Planned.slice("S2", "Recovery intent two of " + number, List.of("AC-2"))));
                    versions.put(number, 1);
                }
                var iteration = shop.post(shop.owner, "/iterations", Map.of("goal", "All")).path("number").asInt();
                shop.commit(iteration, versions);

                var slices = """
                        select requirement || ' ' || requirement_slice from work_management.work_item
                        where requirement is not null order by 1""";
                try (var connection = factory.database(); var statement = connection.createStatement()) {
                    connection.setAutoCommit(false);
                    // The iteration is active in its transaction by now, and its work items cannot be stored.
                    statement.execute("lock table work_management.work_item in share mode");
                    var start = CompletableFuture.runAsync(() -> shop.act(shop.owner, iteration, "start", Map.of()));
                    await().atMost(Duration.ofSeconds(30)).until(() -> query(factory, """
                            select relation::regclass::text from pg_locks
                            where not granted and relation = 'work_management.work_item'::regclass"""),
                            waiting -> !waiting.isEmpty());
                    factory.kill(Service.CONTROL_PLANE);
                    connection.rollback();
                    assertThat(start).failsWithin(Duration.ofSeconds(30));
                }
                assertThat(query(factory, slices)).isEmpty();
                factory.start(Service.CONTROL_PLANE);
                assertThat(shop.iteration(iteration).path("status").asString()).isEqualTo("PLANNED");

                shop.act(shop.owner, iteration, "start", Map.of());
                factory.kill(Service.CONTROL_PLANE);
                factory.start(Service.CONTROL_PLANE);
                // Whoever did not hear the answer asks again.
                shop.act(shop.owner, iteration, "start", Map.of());

                await().atMost(Duration.ofSeconds(60)).until(() -> query(factory, """
                        select distinct work_item_id::text from agent_execution.run where stage = 'specify'""").size() == 6);
                assertThat(query(factory, slices)).containsExactly("1 S1", "1 S2", "2 S1", "2 S2", "3 S1", "3 S2");
                assertThat(query(factory, "select id::text from agent_execution.run where stage = 'specify'")).hasSize(6);
            } finally {
                removeNewSandboxes(factory, before);
            }
        }
    }

    @Test
    void aGateIsDecidedAfterARestartOfTheControlPlaneAndTheWorkGoesOnOnce() throws Exception {
        var before = sandboxes(Factory.containerCli());

        try (var claude = new FakeClaude();
                var factory = factory(claude, "10s")) {
            try {
                factory.start();
                var http = factory.api();
                var id = submit(http, "Recovery intent intent-000");
                await().atMost(Duration.ofSeconds(60))
                        .until(() -> query(factory, "select id::text from governance.gate where status = 'OPEN'")
                                .size() == 1);

                factory.restart(Service.CONTROL_PLANE);

                assertThat(factory.approve(id)).isTrue();
                var item = await().atMost(Duration.ofSeconds(60))
                        .until(() -> workItems(http, Map.of(id, "")).get(id), RecoveryIT::ended);
                assertThat(item.path("status").asString()).isEqualTo("DONE");
                assertThat(query(factory, "select stage from agent_execution.run order by requested_at"))
                        .containsExactly("implement", "test", "review", "security");
                assertThat(query(factory, "select id::text from governance.gate")).hasSize(1);
                assertThat(query(factory, "select approver from governance.gate_decision")).hasSize(1);
                assertThat(query(factory, "select workflow_uuid from dbos.workflow_status where name = 'gateDecided'"))
                        .hasSize(1);
            } finally {
                removeNewSandboxes(factory, before);
            }
        }
    }

    @Test
    void aKillBetweenThePushAndTheOpeningOfThePullRequestStillGivesOnePullRequest() throws Exception {
        var before = sandboxes(Factory.containerCli());

        try (var claude = new FakeClaude();
                var factory = factory(claude, "10s")) {
            try {
                factory.start();
                var http = factory.api();
                var github = factory.github();
                github.holdReached = new java.util.concurrent.CountDownLatch(1);
                github.holdRelease = new java.util.concurrent.CountDownLatch(1);
                var id = http.post()
                        .uri("/intents")
                        .body(Map.of("repository", "pr", "text", "Documentation intent: kill while delivering"))
                        .retrieve()
                        .body(JsonNode.class)
                        .path("id")
                        .asString();
                assertThat(github.holdReached.await(90, TimeUnit.SECONDS)).isTrue();
                // The branch is pushed, and the pull request is not there yet.
                assertThat(github.branch("acme/pr", "asf/" + id)).isNotNull();
                assertThat(github.pullRequests("acme/pr")).isEmpty();

                factory.kill(Service.CONTROL_PLANE);
                var release = github.holdRelease;
                github.holdRelease = null;
                release.countDown();
                factory.start(Service.CONTROL_PLANE);

                var item = await().atMost(Duration.ofSeconds(90))
                        .until(() -> workItems(http, Map.of(id, "")).get(id), RecoveryIT::ended);
                assertThat(item.path("status").asString()).isEqualTo("IN_REVIEW");
                assertThat(github.pullRequests("acme/pr")).hasSize(1);
                assertThat(github.pullRequests("acme/pr").getFirst().head()).isEqualTo("asf/" + id);
                assertThat(query(factory, "select status from change_delivery.change_set"))
                        .containsExactly("OPEN");
            } finally {
                removeNewSandboxes(factory, before);
            }
        }
    }

    /**
     * A signed release of two repositories, with the control plane killed after it recorded the tag of one and before
     * it recorded that of the other, which the platform has already made.
     */
    @Test
    void aKillBetweenTwoTagsLeavesEachRepositoryWithOneTagOnTheSignedCommit() throws Exception {
        var before = sandboxes(Factory.containerCli());
        try (var claude = new FakeClaude();
                var factory = factory(claude, "10s")) {
            try {
                factory.start();
                var github = factory.github();
                var http = factory.api();
                releasingTwoRepositories(factory);
                var starts = Map.of(
                        "pr", github.branch("acme/pr", "main"), "lib", github.branch("acme/lib", "main"));
                var heads = Map.of(
                        "acme/pr", github.commit("acme/pr", "main", "a.txt", "a", "ann-gh"),
                        "acme/lib", github.commit("acme/lib", "main", "b.txt", "b", "ann-gh"));
                var release = "/projects/released/releases/1";
                http.post().uri("/projects/released/releases")
                        .body(Map.of("version", "1.0", "from", starts))
                        .retrieve()
                        .toBodilessEntity();
                var read = await().atMost(Duration.ofSeconds(60))
                        .until(
                                () -> http.get().uri(release).retrieve().body(JsonNode.class),
                                found -> !found.path("reading").asBoolean());
                var stated = http.post().uri(release + "/statements")
                        .body(Map.of(
                                "revision", read.path("revision").asInt(),
                                "text", "Written by hand",
                                "covers", read.path("openPoints").valueStream()
                                        .map(point -> point.path("key").asString())
                                        .toList()))
                        .retrieve()
                        .body(JsonNode.class);
                var submitted = http.post().uri(release + "/submit")
                        .body(Map.of("revision", stated.path("revision").asInt()))
                        .retrieve()
                        .body(JsonNode.class);

                github.holdTagReached = new java.util.concurrent.CountDownLatch(1);
                github.holdTagRelease = new java.util.concurrent.CountDownLatch(1);
                factory.client(Service.CONTROL_PLANE)
                        .build()
                        .post()
                        .uri(release + "/approve")
                        .header("Authorization", "Bearer " + factory.approverToken("product-owner"))
                        .body(Map.of(
                                "role", "product-owner",
                                "digest", submitted.path("signOff").path("digest").asString()))
                        .retrieve()
                        .toBodilessEntity();
                assertThat(github.holdTagReached.await(90, TimeUnit.SECONDS)).isTrue();
                // Both tags exist on the platform, and the factory knows of one.
                assertThat(http.get().uri(release).retrieve().body(JsonNode.class).path("repositories").valueStream()
                                .filter(repository -> !repository.path("tag").isNull()))
                        .hasSize(1);

                factory.kill(Service.CONTROL_PLANE);
                var held = github.holdTagRelease;
                github.holdTagRelease = null;
                held.countDown();
                factory.start(Service.CONTROL_PLANE);

                var released = await().atMost(Duration.ofSeconds(120))
                        .until(
                                () -> http.get().uri(release).retrieve().body(JsonNode.class),
                                found -> found.path("status").asString().equals("RELEASED"));
                assertThat(released.path("repositories").valueStream().map(one -> one.path("tag").asString()))
                        .containsExactly("v1.0", "v1.0");
                for (var repository : heads.entrySet()) {
                    assertThat(github.tags(repository.getKey())).containsExactly("v1.0");
                    assertThat(github.taggedCommit(repository.getKey(), "v1.0")).isEqualTo(repository.getValue());
                }
            } finally {
                removeNewSandboxes(factory, before);
            }
        }
    }

    /**
     * Adds a second repository on GitHub, {@code lib}, and a project {@code released} of both, whose workflow asks the
     * product owner to sign off releases. The processes that read them start again.
     */
    private void releasingTwoRepositories(Factory factory) throws Exception {
        var library = Files.createDirectory(repositories.resolve("lib"));
        DemoRepository.createIn(library);
        factory.github().create("acme/lib", library);
        var configured = Files.writeString(
                repositories.resolve("with-lib.yaml"),
                Files.readString(repositories.resolve("repositories.yaml")) + """

                        asf.sandbox.repositories.lib.url: %s/acme/lib.git
                        asf.sandbox.repositories.lib.github: acme/lib
                        asf.sandbox.repositories.lib.base: main
                        """.formatted(factory.github().url()));
        var workflows = Files.createDirectory(repositories.resolve("releasing-workflows"));
        var shipped = Factory.shippedWorkflows();
        try (var files = Files.list(shipped)) {
            for (var file : files.toList()) {
                Files.copy(file, workflows.resolve(file.getFileName()));
            }
        }
        Files.writeString(
                workflows.resolve("releasing-1.0.0.yaml"),
                Files.readString(shipped.resolve("simple-2.0.0.yaml"))
                                .replace("workflow: simple", "workflow: releasing")
                                .replace("version: 2.0.0", "version: 1.0.0")
                        + """
                        release:
                          approvers: [product-owner]
                        """);
        // The execution runtime says which repositories there are.
        factory.restart(Service.EXECUTION, Map.of("ASF_REPOSITORIES_FILE", configured.toString()));
        factory.restart(Service.CONTROL_PLANE, Map.of(
                "ASF_REPOSITORIES_FILE", configured.toString(), "ASF_WORKFLOWS_DIR", workflows.toString()));
        var project = Planned.project("released", "releasing@1.0.0", List.of("pr", "lib"));
        project.put("members", List.of("e2e-code-owner", "e2e-security", "e2e-product-owner"));
        project.put("approvers", Map.of(
                "code-owner", List.of("e2e-code-owner"),
                "security", List.of("e2e-security"),
                "product-owner", List.of("e2e-product-owner")));
        factory.api().post().uri("/projects").body(project).retrieve().toBodilessEntity();
    }

    @Test
    void aKillAroundTheRepetitionAndThePostingOfADiagnosisGivesOneRerunAndOneComment() throws Exception {
        var before = sandboxes(Factory.containerCli());

        try (var claude = new FakeClaude();
                var factory = factory(claude, "10s")) {
            try {
                factory.start();
                var http = factory.api();
                var github = factory.github();
                github.createBranch("acme/pr", "broken");
                var head = github.commit("acme/pr", "broken", "Feature.java", "class Feature {\n}\n", "someone");
                var number = github.openByPerson("acme/pr", "broken", "Add it", "Please", "someone", "acme/pr");
                github.checkRun("acme/pr", head, "build", "failure", "1 failed", "expected hello\n");
                github.holdRerunReached = new java.util.concurrent.CountDownLatch(1);
                github.holdRerunRelease = new java.util.concurrent.CountDownLatch(1);
                var id = http.post()
                        .uri("/build-diagnoses")
                        .body(Map.of("repository", "pr", "pullRequest", number))
                        .retrieve()
                        .body(JsonNode.class)
                        .path("id")
                        .asString();
                assertThat(github.holdRerunReached.await(3, TimeUnit.MINUTES)).isTrue();
                // GitHub runs the build again, and the control plane never got the answer.
                github.holdReviewReached = new java.util.concurrent.CountDownLatch(1);
                github.holdReviewRelease = new java.util.concurrent.CountDownLatch(1);
                factory.kill(Service.CONTROL_PLANE);
                var rerun = github.holdRerunRelease;
                github.holdRerunRelease = null;
                rerun.countDown();
                factory.start(Service.CONTROL_PLANE);

                assertThat(github.holdReviewReached.await(3, TimeUnit.MINUTES)).isTrue();
                assertThat(github.posted).hasSize(1);
                factory.kill(Service.CONTROL_PLANE);
                var release = github.holdReviewRelease;
                github.holdReviewRelease = null;
                release.countDown();
                factory.start(Service.CONTROL_PLANE);

                var item = await().atMost(Duration.ofSeconds(90))
                        .until(() -> workItems(http, Map.of(id, "")).get(id), RecoveryIT::ended);
                assertThat(item.path("status").asString()).isEqualTo("DONE");
                assertThat(github.posted).hasSize(1);
                assertThat(github.reruns).hasSize(1);
            } finally {
                removeNewSandboxes(factory, before);
            }
        }
    }

    @Test
    void aKillBetweenThePostingOfAReviewAndItsEventStillGivesOneReview() throws Exception {
        var before = sandboxes(Factory.containerCli());

        try (var claude = new FakeClaude();
                var factory = factory(claude, "10s")) {
            try {
                factory.start();
                var http = factory.api();
                var github = factory.github();
                github.createBranch("acme/pr", "feature");
                github.commit("acme/pr", "feature", "Feature.java", "class Feature {\n}\n", "someone");
                var number = github.openByPerson("acme/pr", "feature", "Add it", "Please", "someone", "acme/pr");
                github.holdReviewReached = new java.util.concurrent.CountDownLatch(1);
                github.holdReviewRelease = new java.util.concurrent.CountDownLatch(1);
                var id = http.post()
                        .uri("/pull-request-reviews")
                        .body(Map.of("repository", "pr", "pullRequest", number))
                        .retrieve()
                        .body(JsonNode.class)
                        .path("id")
                        .asString();
                assertThat(github.holdReviewReached.await(3, TimeUnit.MINUTES)).isTrue();
                // GitHub has the review, and the control plane has not recorded it.
                assertThat(github.posted).hasSize(1);

                factory.kill(Service.CONTROL_PLANE);
                var release = github.holdReviewRelease;
                github.holdReviewRelease = null;
                release.countDown();
                factory.start(Service.CONTROL_PLANE);

                var item = await().atMost(Duration.ofSeconds(90))
                        .until(() -> workItems(http, Map.of(id, "")).get(id), RecoveryIT::ended);
                assertThat(item.path("status").asString()).isEqualTo("DONE");
                assertThat(github.posted).hasSize(1);
                assertThat(query(factory, "select state from change_delivery.pull_request_review"))
                        .containsExactly("POSTED");
            } finally {
                removeNewSandboxes(factory, before);
            }
        }
    }

    @Test
    void aKillBetweenThePushOfARoundAndItsEventGivesOneNewCommit() throws Exception {
        var before = sandboxes(Factory.containerCli());

        try (var claude = new FakeClaude();
                var factory = factory(claude, "10s")) {
            try {
                factory.start();
                var http = factory.api();
                var github = factory.github();
                var id = http.post()
                        .uri("/intents")
                        .body(Map.of("repository", "pr", "text", "Pull request intent: kill while a round pushes"))
                        .retrieve()
                        .body(JsonNode.class)
                        .path("id")
                        .asString();
                approveAndAwaitEnd(factory, http, Map.of(id, ""));
                var first = github.branch("acme/pr", "asf/" + id);
                assertThat(query(factory, "select status from work_management.work_item")).contains("IN_REVIEW");
                github.writer("acme/pr", "reviewer-gh");
                github.holdPushReached = new java.util.concurrent.CountDownLatch(1);
                github.holdPushRelease = new java.util.concurrent.CountDownLatch(1);
                github.review("acme/pr", github.pullRequests("acme/pr").getFirst().number(), "reviewer-gh",
                        "CHANGES_REQUESTED", "Change it.");

                // The round runs and its gate is approved; its push reaches the branch, and its answer is held.
                await().atMost(Duration.ofMinutes(3))
                        .pollInterval(Duration.ofSeconds(1))
                        .until(() -> {
                            factory.approve(id);
                            return github.holdPushReached.await(1, TimeUnit.SECONDS);
                        });
                var pushed = github.branch("acme/pr", "asf/" + id);
                assertThat(pushed).isNotEqualTo(first);
                assertThat(query(factory, "select status from change_delivery.change_set")).containsExactly("REVISING");

                factory.kill(Service.CONTROL_PLANE);
                var release = github.holdPushRelease;
                github.holdPushRelease = null;
                release.countDown();
                factory.start(Service.CONTROL_PLANE);

                await().atMost(Duration.ofSeconds(120))
                        .until(() -> query(factory, "select status from work_management.work_item")
                                .contains("IN_REVIEW")
                                && query(factory, "select status from change_delivery.change_set")
                                        .equals(List.of("OPEN")));
                // The restarted control plane found the commit on the branch and adopted it: one new commit.
                assertThat(github.branch("acme/pr", "asf/" + id)).isEqualTo(pushed);
                var repository = github.repository("acme/pr");
                assertThat(new String(new ProcessBuilder("git", "rev-list", "--count", "main..asf/" + id)
                                        .directory(repository.toFile())
                                        .start()
                                        .getInputStream()
                                        .readAllBytes())
                                .strip())
                        .isEqualTo("2");
                assertThat(github.pullRequests("acme/pr")).hasSize(1);
            } finally {
                removeNewSandboxes(factory, before);
            }
        }
    }

    /** Approves every gate and waits until every work item is done or blocked. */
    private static Map<String, JsonNode> approveAndAwaitEnd(
            Factory factory, RestClient http, Map<String, String> items) {
        return await().atMost(Duration.ofMinutes(3))
                .pollInterval(Duration.ofSeconds(1))
                .until(
                        () -> {
                            var all = workItems(http, items);
                            all.forEach((id, item) -> {
                                if (item.path("status").asString().equals("AWAITING_APPROVAL")) {
                                    factory.approve(id);
                                }
                            });
                            return all;
                        },
                        all -> all.values().stream().allMatch(RecoveryIT::ended));
    }

    /** With two workers. */
    private Factory factory(FakeClaude claude, String lease) {
        return new Factory(
                        claude.url(),
                        repositories,
                        DemoRepository::createIn,
                        "test-key",
                        Map.of(Service.CONTROL_PLANE, Map.of("ASF_RUN_LEASE", lease)))
                .workers(2);
    }

    private static Path workerLog(int worker) {
        return Path.of("target/asf-agent-worker-runtime%s.log".formatted(worker == 0 ? "" : "-2"));
    }

    private static boolean logged(Path log, String text) throws IOException {
        return Files.readString(log).contains(text);
    }

    private static void removeNewSandboxes(Factory factory, List<String> before) throws Exception {
        for (var sandbox : newSandboxes(factory.cli(), before)) {
            run(factory.cli(), "rm", "--force", sandbox);
        }
    }

    /**
     * Every third fault freezes a worker for longer than the lease and lets it go on, so that it still acts on
     * runs that have passed to another attempt. The others kill a process and start it again.
     */
    private static int disturbWhileUnfinished(
            Factory factory, RestClient http, Map<String, String> items, Random random, Duration limit)
            throws Exception {
        var deadline = System.nanoTime() + limit.toNanos();
        int faults = 0;
        while (System.nanoTime() < deadline) {
            // Far enough apart that most runs still finish: a fault can cost every run under way an attempt.
            Thread.sleep(random.nextInt(2000, 8000));
            if (workItems(http, items).values().stream().allMatch(RecoveryIT::atRest)) {
                break;
            }
            if (++faults % 3 == 2) {
                var worker = random.nextInt(2);
                var frozen = random.nextInt(11_000, 16_000);
                log("fault %d: freeze WORKER %d for %d ms".formatted(faults, worker, frozen));
                factory.freeze(Service.WORKER, worker);
                Thread.sleep(frozen);
                factory.resume(Service.WORKER, worker);
            } else {
                var victim = VICTIMS.get(random.nextInt(VICTIMS.size()));
                var downtime = random.nextInt(100, 2000);
                log("fault %d: kill %s %d for %d ms".formatted(faults, victim.service(), victim.number(), downtime));
                factory.kill(victim.service(), victim.number());
                Thread.sleep(downtime);
                factory.start(victim.service(), victim.number());
            }
        }
        return faults;
    }

    /** The invariants of the design. All violations are reported together. */
    private static void check(
            Factory factory,
            RestClient http,
            Map<String, String> items,
            Map<String, JsonNode> ended,
            List<String> sandboxesBefore,
            long seed)
            throws Exception {
        var softly = new SoftAssertions();
        var done = 0;

        for (var entry : ended.entrySet()) {
            var marker = items.get(entry.getKey());
            var item = entry.getValue();
            if (item.path("status").asString().equals("BLOCKED")) {
                var reason = item.path("blockedReason").asString();
                softly.assertThat(reason.endsWith(EXHAUSTED) || reason.endsWith(CHECKS_EXHAUSTED))
                        .as("1: %s is blocked for another reason than used-up attempts: %s", marker, reason)
                        .isTrue();
                continue;
            }
            done++;
            var patch = http.get().uri("/work-items/{id}/changes", entry.getKey()).retrieve().body(String.class);
            var markers = FakeClaude.INTENT_MARKER
                    .matcher(patch == null ? "" : patch)
                    .results()
                    .map(result -> result.group())
                    .collect(Collectors.toSet());
            softly.assertThat(markers).as("4: the change of %s", marker).containsExactly(marker);
        }
        log("%d done, %d blocked".formatted(done, ended.size() - done));
        softly.assertThat(done)
                .as("6: intents delivered of %d; the others used up their attempts", ended.size())
                .isGreaterThanOrEqualTo((int) Math.ceil(ended.size() * MIN_DELIVERED));

        softly.assertThat(query(factory, """
                        select work_item_id || ' ' || stage from agent_execution.run
                        where status = 'SUCCEEDED' group by work_item_id, stage having count(*) > 1"""))
                .as("2: stages with more than one successful run")
                .isEmpty();

        // The last events may still be on their way when the last work item ends.
        var undelivered = "select type || ' ' || event_id from platform.outbox where published_at is null";
        var unfinished = "select name || ' ' || workflow_uuid || ' ' || status from dbos.workflow_status"
                + " where status <> 'SUCCESS'";
        softly.assertThat(settled(factory, undelivered)).as("3: undelivered events").isEmpty();
        softly.assertThat(settled(factory, unfinished)).as("3: unfinished workflows").isEmpty();

        // A removal that failed is tried again by a sweep, and a sandbox whose claim ended is removed for the last time
        // two minutes after that, so the last one may take up to three minutes to go.
        var left = newSandboxes(factory.cli(), sandboxesBefore);
        for (var deadline = System.nanoTime() + Duration.ofMinutes(3).toNanos();
                !left.isEmpty() && System.nanoTime() < deadline;
                left = newSandboxes(factory.cli(), sandboxesBefore)) {
            Thread.sleep(500);
        }
        for (var sandbox : left) {
            // The name is asf-<run>-<attempt>.
            var runId = sandbox.substring("asf-".length(), sandbox.lastIndexOf('-'));
            log("left behind: %s, of a run that is %s".formatted(sandbox, query(factory, """
                    select stage || ' ' || status || ' after attempt ' || attempt
                    from agent_execution.run where id = '%s'""".formatted(runId))));
        }
        softly.assertThat(left).as("5: sandboxes left behind").isEmpty();

        log("repeat this sequence of faults with -Dasf.recovery.seed=" + seed);
        softly.assertAll();
    }

    private static Duration deadline(int intents) {
        return Duration.ofSeconds(60 + intents * 6L);
    }

    /** Nothing runs for it, until a person acts if it waits for one. */
    private static boolean atRest(JsonNode item) {
        return ended(item) || item.path("status").asString().equals("AWAITING_APPROVAL");
    }

    private static boolean ended(JsonNode item) {
        var status = item.path("status").asString();
        // In review, a work item waits for people, as one that is done does for nothing.
        return status.equals("DONE") || status.equals("BLOCKED") || status.equals("IN_REVIEW");
    }

    private static String submit(RestClient http, String text) {
        return http.post()
                .uri("/intents")
                .body(Map.of("repository", "demo", "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private static Map<String, JsonNode> workItems(RestClient http, Map<String, String> items) {
        var all = new LinkedHashMap<String, JsonNode>();
        items.keySet().forEach(id -> all.put(id, http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class)));
        return all;
    }

    /** The rows once there are none, or those that are still there after a while. */
    private static List<String> settled(Factory factory, String sql) throws Exception {
        var deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        var rows = query(factory, sql);
        while (!rows.isEmpty() && System.nanoTime() < deadline) {
            Thread.sleep(500);
            rows = query(factory, sql);
        }
        return rows;
    }

    private static List<String> query(Factory factory, String sql) throws SQLException {
        try (var connection = factory.database();
                var statement = connection.createStatement();
                var result = statement.executeQuery(sql)) {
            var rows = new ArrayList<String>();
            while (result.next()) {
                rows.add(result.getString(1));
            }
            return rows;
        }
    }

    private static List<String> newSandboxes(String cli, List<String> before) throws Exception {
        var sandboxes = new ArrayList<>(sandboxes(cli));
        sandboxes.removeAll(before);
        return sandboxes;
    }

    private static List<String> sandboxes(String cli) throws Exception {
        return run(cli, "ps", "--filter", "name=asf-", "--format", "{{.Names}}").lines().toList();
    }

    private static String run(String... command) throws Exception {
        var process = new ProcessBuilder(command).start();
        var output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).isZero();
        return output;
    }

    private static void log(String message) {
        System.out.println("RecoveryIT: " + message);
    }
}
