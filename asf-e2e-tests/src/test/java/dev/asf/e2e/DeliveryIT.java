package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import dev.asf.e2e.Factory.Service;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Runs every process of the factory, with real sandboxes on a real repository. Only Claude is fake. */
class DeliveryIT {

    private static FakeClaude claude;
    private static Factory factory;

    @TempDir
    static Path repositories;

    private static RestClient http;
    @BeforeAll
    static void startFactory() throws Exception {
        claude = new FakeClaude();
        factory = new Factory(claude.url(), repositories);
        factory.start();
        http = factory.api();
    }

    /** A test must not count a sandbox of an earlier test that is still being removed. */
    @BeforeEach
    void awaitSandboxRemoval() {
        awaitSandboxes(List.of());
    }

    @AfterAll
    static void stopFactory() {
        if (factory != null) {
            factory.close();
        }
        claude.close();
    }

    @Test
    void agentsDeliverAnIntent() throws SQLException {
        var item = submit("Add a health endpoint");

        awaitDone(item, 60);

        var calls = callsFor("Add a health endpoint");
        assertThat(calls).hasSize(8);
        var first = calls.getFirst();
        assertThat(first.path("system").asString()).contains("You are the Coder agent");
        assertThat(first.path("output_config").path("format").path("type").asString()).isEqualTo("json_schema");
        assertThat(first.path("tools").valueStream().map(t -> t.path("name").asString()))
                .containsExactlyInAnyOrder("read_file", "write_file", "edit_file", "run_command");

        var conversation = calls.get(3).path("messages");
        assertThat(conversation.size()).isEqualTo(7);
        assertThat(conversation.path(1).path("content").path(0).path("signature").asString())
                .isEqualTo(FakeClaude.SIGNATURE);
        assertThat(conversation.path(2).toString()).contains("<tool-output-", "Done", "\"is_error\":false");
        assertThat(conversation.path(4).toString()).contains("old_text was not found").contains("\"is_error\":true");
        assertThat(conversation.path(6).toString()).contains("Exit code 0").contains("hello from 0").contains("A demo");

        // The Tester starts from a fresh sandbox that has the Coder's file.
        var tester = calls.stream().filter(DeliveryIT::isTester).reduce((_, later) -> later).orElseThrow();
        assertThat(tester.path("system").asString()).contains("You are the Tester agent");
        assertThat(tester.path("messages").path(0).toString()).contains("report of the coder");
        assertThat(tester.path("messages").path(2).toString()).contains("hello from 0");

        var patch = http.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
        assertThat(patch).contains("+++ b/greet.sh").contains("+echo 'hello from 0'");

        // One record for each call of the two agents, with its outcome and without its content.
        var invoked = toolInvocations(item);
        assertThat(invoked.stream().map(call -> call.role() + " " + call.tool() + " " + call.outcome()))
                .containsExactly(
                        "coder write_file OK",
                        "coder edit_file ERROR",
                        "coder run_command OK",
                        "tester run_command OK");
        assertThat(invoked).allSatisfy(call -> assertThat(call.payload())
                .contains("argumentsSha256", "resultSha256")
                .doesNotContain("greet", "hello", "A demo", "goodbye"));
    }

    @Test
    void anAnswerThatTakesLongerThanAProxyAllowsIsDeliveredWithOneCallPerStep() {
        // The proxy of the factory cuts a connection after 2 seconds of silence.
        claude.delayMillis = 5000;
        try {
            var item = submit("Add a status endpoint behind a proxy");

            awaitDone(item, 120);

            assertThat(callsFor("Add a status endpoint behind a proxy")).hasSize(8);
        } finally {
            claude.delayMillis = 0;
        }
    }

    @Test
    void cancellingAWorkItemEndsItsModelCall() throws Exception {
        var hold = claude.holdOpen("Cancel me during the call");
        var item = submit("Cancel me during the call");
        hold.held.get(60, TimeUnit.SECONDS);

        http.post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();

        hold.abandoned.get(30, TimeUnit.SECONDS);
        assertThat(callsFor("Cancel me during the call")).hasSize(1);
    }

    /** Invented, and assembled here, so that no scanner reports this repository. */
    private static final String INVENTED_KEY = "AKIA" + "IOSFODNN7EXAMPLQ";

    @Test
    void agentsWorkOnAFileWithAKeyWithoutTheModelSeeingIt() throws Exception {
        var repository = repositories.resolve("demo");
        Files.writeString(repository.resolve(FakeClaude.SECRETS_FILE), "AWS_ACCESS_KEY_ID=" + INVENTED_KEY + "\n");
        for (var command : List.of(
                List.of("git", "add", "."),
                List.of("git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "secrets"))) {
            assertThat(new ProcessBuilder(command).directory(repository.toFile()).start().waitFor()).isZero();
        }
        var item = submit("Redaction intent: add a region");

        awaitDone(item, 90);

        var calls = callsFor("Redaction intent");
        assertThat(calls).hasSize(6);
        assertThat(calls).allSatisfy(call -> assertThat(call.toString()).doesNotContain(INVENTED_KEY));
        // The edit that quoted the placeholder found the line, and the file kept the key.
        var patch = http.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
        assertThat(patch).contains("+REGION=eu").contains("AWS_ACCESS_KEY_ID=" + INVENTED_KEY);
        assertThat(patch).doesNotContain("[redacted:");
        var coder = calls.stream().filter(call -> isCoder(call)).toList();
        assertThat(coder.getLast().path("messages").toString()).doesNotContain("old_text was not found");
        // The report keeps the placeholder.
        var report = coderReport(item);
        assertThat(report).contains("[redacted:aws-access-key:").doesNotContain(INVENTED_KEY);
        // The redaction is stored with the tool call whose result held the key, and not its value.
        assertThat(redactions(item)).containsExactly("run_command aws-access-key");

        // The transcripts of both agents: no key, the prompts, the reasoning, the tool calls and the final answer.
        assertThat(coder.getFirst().path("thinking").path("display").asString()).isEqualTo("summarized");
        var runs = runsOf(item);
        assertThat(runs.keySet()).containsExactly("coder", "tester", "reviewer", "security");
        for (var run : runs.entrySet()) {
            var transcript = awaitTranscript(run.getValue());
            assertThat(transcript).doesNotContain(INVENTED_KEY).contains(FakeClaude.REASONING);
            assertThat(transcript).contains("Redaction intent").contains("You are the " + Character.toUpperCase(run.getKey().charAt(0)) + run.getKey().substring(1));
            assertThat(transcript).contains("\"outcome\":\"COMPLETED\"");
        }
        var coderTranscript = awaitTranscript(runs.get("coder"));
        assertThat(coderTranscript).contains("run_command", "\"outcome\":\"TOOL_CALLS\"", "[redacted:aws-access-key:");
        // Each tool call that the ledger recorded is in the transcript under its ID, with its result.
        var ledger = toolCallIds(runs.get("coder"));
        assertThat(ledger).isNotEmpty();
        assertThat(ledger).allSatisfy(id -> assertThat(coderTranscript).contains("\"id\":\"" + id + "\"", "\"callId\":\"" + id + "\""));
    }

    @Test
    void everyAgentStartsWithTheStandardsOfTheRepositoryAsTheyWereBeforeTheChange() throws Exception {
        var repository = repositories.resolve("demo");
        var before = output(repository, "rev-parse", "HEAD");
        Files.writeString(repository.resolve("AGENTS.md"),
                "Indent with tabs.\nThe mirror uses AWS_ACCESS_KEY_ID=" + INVENTED_KEY + "\n");
        Files.createDirectories(repository.resolve("billing"));
        Files.writeString(repository.resolve("billing/AGENTS.md"), "Money is counted in cents.\n");
        git(repository, "add", ".");
        git(repository, "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "standards");
        try {
            var head = output(repository, "rev-parse", "HEAD");
            var item = submit("Pack intent: tidy the billing module");

            awaitDone(item, 120);

            var calls = callsFor("Pack intent");
            assertThat(calls).allSatisfy(call -> assertThat(call.toString()).doesNotContain(INVENTED_KEY));
            var packs = new java.util.LinkedHashMap<String, String>();
            for (var role : List.of("Coder", "Tester", "Reviewer", "Security")) {
                var first = calls.stream()
                        .filter(call -> call.path("system").asString().contains("You are the " + role + " agent"))
                        .findFirst()
                        .orElseThrow();
                assertThat(first.path("messages").size()).isOne();
                var pack = packOf(first);
                assertThat(pack)
                        .contains("Indent with tabs.", "[redacted:aws-access-key:", "Money is counted in cents.")
                        .contains("## Map of the repository")
                        .doesNotContain("Indent with spaces.");
                packs.put(role, pack);
            }
            var note = "(The change under work alters this file. This is the file from before it.)\n";
            assertThat(packs.get("Coder")).doesNotContain(note);
            assertThat(packs.get("Reviewer")).contains("## AGENTS.md\n" + note);
            // But for the note and the marker, which is new for every run, the pack is that of the Coder.
            var unmarked = new java.util.function.UnaryOperator<String>() {
                @Override
                public String apply(String pack) {
                    return pack.replace(note, "")
                            .replaceAll("repository-context-[0-9a-f]{32}", "repository-context")
                            // The placeholder of a secret is numbered for each run.
                            .replaceAll("\\[redacted:[^]]+]", "[redacted]");
                }
            };
            assertThat(unmarked.apply(packs.get("Reviewer"))).isEqualTo(unmarked.apply(packs.get("Coder")));

            var attempts = factory.api().get().uri("/work-items/{id}/context-packs", item)
                    .retrieve().body(JsonNode.class).path("attempts");
            assertThat(attempts.valueStream().map(attempt -> attempt.path("agentRole").asString()))
                    .containsExactly("coder", "tester", "reviewer", "security");
            assertThat(attempts.valueStream()).allSatisfy(attempt -> {
                assertThat(attempt.path("commit").asString()).isEqualTo(head);
                assertThat(attempt.path("reason").isNull()).isTrue();
                assertThat(attempt.path("parts").valueStream().map(part -> part.path("path").asString()))
                        .containsExactly("AGENTS.md", "billing/AGENTS.md", "(map)");
            });
        } finally {
            git(repository, "reset", "--quiet", "--hard", before);
        }
    }

    /** The context pack in the first prompt of a run. */
    private static String packOf(JsonNode call) {
        var content = call.path("messages").path(0).path("content");
        var text = content.isString()
                ? content.asString()
                : content.valueStream()
                        .map(block -> block.path("text").asString(""))
                        .collect(java.util.stream.Collectors.joining());
        var start = text.indexOf("<repository-context-");
        assertThat(start).as(text).isNotNegative();
        var end = text.indexOf("</repository-context-", start);
        return text.substring(start, text.indexOf('>', end) + 1);
    }

    @Test
    void aSummaryTakesThePlaceOfEarlierTurnsAndTheWorkIsFinished() throws Exception {
        var repository = repositories.resolve("demo");
        Files.writeString(
                repository.resolve(FakeClaude.COMPACTION_FILE), "AWS_ACCESS_KEY_ID=" + INVENTED_KEY + "\n");
        for (var command : List.of(
                List.of("git", "add", "."),
                List.of("git", "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "compaction"))) {
            assertThat(new ProcessBuilder(command).directory(repository.toFile()).start().waitFor()).isZero();
        }
        var item = submit("Compaction intent: add a region");

        awaitDone(item, 90);

        var coder = callsFor("Compaction intent").stream().filter(call -> isCoder(call)).toList();
        assertThat(coder).hasSize(4);
        // The call after the summary holds all earlier turns, the summary and the task again.
        var before = coder.get(1).path("messages").valueStream().toList();
        var after = coder.get(2).path("messages").valueStream().toList();
        assertThat(after).hasSize(before.size() + 2);
        assertThat(after.subList(0, before.size())).isEqualTo(before);
        assertThat(after.get(before.size()).toString()).contains(FakeClaude.SUMMARY);
        assertThat(after.getLast().toString()).contains("Compaction intent: add a region");
        assertThat(coder).allSatisfy(call -> assertThat(call.toString()).doesNotContain(INVENTED_KEY));
        // The key was read before the summary, and the edit after it wrote the line with the key.
        var patch = http.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
        assertThat(patch).contains("+REGION=eu").doesNotContain("[redacted:");
        assertThat(patch).contains("AWS_ACCESS_KEY_ID=" + INVENTED_KEY);

        // The cost includes the summary: $4 and $20 per million tokens of input and output.
        var usage = awaitCalls(item, 7);
        var summary = new BigDecimal("0.000004").multiply(BigDecimal.valueOf(FakeClaude.SUMMARY_INPUT_TOKENS))
                .add(new BigDecimal("0.00002").multiply(BigDecimal.valueOf(FakeClaude.SUMMARY_OUTPUT_TOKENS)));
        assertThat(usage.path("runs").path(0).path("costUsd").decimalValue())
                .isEqualByComparingTo(cost(3).add(summary));

        var transcript = JsonMapper.shared().readTree(awaitTranscript(runsOf(item).get("coder")));
        var entries = transcript.path("attempts").path(0).path("entries").valueStream().toList();
        assertThat(entries).hasSize(4);
        var shortening = entries.get(1).path("content").path("answer");
        assertThat(shortening.path("outcome").asString()).isEqualTo("COMPACTED");
        assertThat(shortening.path("text").asString()).startsWith(FakeClaude.SUMMARY + "[redacted:");
        // The position of the summary: after the task, the first answer and the output of its tool.
        assertThat(shortening.path("replacesTurnsBefore").asInt()).isEqualTo(3);
        // The replaced turns can be read as before.
        assertThat(entries.get(0).path("content").path("turns").toString()).contains("Compaction intent");
        assertThat(entries.get(1).path("content").path("turns").toString()).contains("toolOutputs");
        // Each entry goes on after the answer of the one before it.
        for (int i = 1; i < entries.size(); i++) {
            var previous = entries.get(i - 1);
            assertThat(entries.get(i).path("firstTurn").asInt())
                    .isEqualTo(previous.path("firstTurn").asInt() + previous.path("content").path("turns").size() + 1);
        }
    }

    @Test
    void workGoesOnWithTheFullConversationWhenNoSummaryComes() {
        var item = submit("Unsummarized intent: write a file");

        awaitDone(item, 60);

        var coder = callsFor("Unsummarized intent").stream().filter(call -> isCoder(call)).toList();
        assertThat(coder).hasSize(4);
        assertThat(coder.get(1).has("context_management")).isTrue();
        // Nothing was replaced, and the following calls do not ask again.
        assertThat(coder.get(2).path("messages")).isEqualTo(coder.get(1).path("messages"));
        assertThat(coder.subList(2, 4)).noneMatch(call -> call.has("context_management"));
    }

    /** The run of each agent role of the work item. */
    private static Map<String, String> runsOf(String item) throws SQLException {
        try (var connection = factory.database();
                var statement = connection.prepareStatement("""
                        select agent_role, id::text from agent_execution.run
                        where work_item_id = ?::uuid order by requested_at""")) {
            statement.setString(1, item);
            try (var rows = statement.executeQuery()) {
                var runs = new java.util.LinkedHashMap<String, String>();
                while (rows.next()) {
                    runs.put(rows.getString(1), rows.getString(2));
                }
                return runs;
            }
        }
    }

    /** The IDs of the calls that the tool gateway had recorded for a run. */
    private static List<String> toolCallIds(String run) throws SQLException {
        try (var connection = factory.database();
                var statement = connection.prepareStatement(
                        "select call_id from agent_execution.tool_call where run_id = ?::uuid and call_id is not null")) {
            statement.setString(1, run);
            try (var rows = statement.executeQuery()) {
                var ids = new ArrayList<String>();
                while (rows.next()) {
                    ids.add(rows.getString(1));
                }
                return ids;
            }
        }
    }

    /** The transcript as an operator reads it, once the gateway has reported the last call of the run. */
    private static String awaitTranscript(String run) {
        var found = new java.util.concurrent.atomic.AtomicReference<String>();
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            var body = factory.api().get().uri("/runs/{id}/transcript", run).retrieve().body(String.class);
            assertThat(body).contains("\"outcome\":\"COMPLETED\"");
            found.set(body);
        });
        return found.get();
    }

    private static String coderReport(String item) throws SQLException {
        try (var connection = factory.database();
                var statement = connection.prepareStatement("""
                        select output from agent_execution.run
                        where work_item_id = ?::uuid and agent_role = 'coder'""")) {
            statement.setString(1, item);
            try (var rows = statement.executeQuery()) {
                assertThat(rows.next()).isTrue();
                return rows.getString(1);
            }
        }
    }

    /** The tool and kind of each redaction of the work item. */
    private static List<String> redactions(String item) throws SQLException {
        try (var connection = factory.database();
                var statement = connection.prepareStatement("""
                        select t.tool || ' ' || d.kind
                        from agent_execution.model_redaction d
                        join agent_execution.run r on r.id = d.run_id
                        join agent_execution.tool_call t on t.run_id = d.run_id and t.call_id = d.place
                        where r.work_item_id = ?::uuid order by 1""")) {
            statement.setString(1, item);
            try (var rows = statement.executeQuery()) {
                var found = new ArrayList<String>();
                while (rows.next()) {
                    found.add(rows.getString(1));
                }
                return found;
            }
        }
    }

    @Test
    void aRoleWithALowLimitGetsAnErrorAndRunsNothingMore() throws Exception {
        var agents = agentsWithCoder(
                "1.0.1", settings -> settings.replace("calls: 500", "calls: 1"), prompt -> prompt);
        factory.restart(Service.CONTROL_PLANE, Map.of("ASF_AGENTS_DIR", agents.toString()));
        try {
            release("coder", "1.0.1");
            var item = submit("Make one tool call only");

            awaitDone(item, 120);

            var conversation = callsFor("Make one tool call only").get(3).path("messages");
            assertThat(conversation.path(4).toString()).contains("limit of 1 tool calls", "\"is_error\":true");
            assertThat(conversation.path(6).toString())
                    .contains("limit of 1 tool calls", "\"is_error\":true")
                    .doesNotContain("Exit code", "hello from");
            assertThat(toolInvocations(item).stream()
                            .filter(call -> call.role().equals("coder"))
                            .map(call -> call.tool() + " " + call.decision()))
                    .containsExactly("write_file ALLOWED", "edit_file DENIED", "run_command DENIED");
        } finally {
            factory.restart(Service.CONTROL_PLANE, Map.of());
            release("coder", "1.2.0");
        }
    }

    /** Only the control plane is restarted: the other processes get the version of each run from it. */
    @Test
    void aReworkRoundKeepsTheVersionAndNewWorkGetsTheNewOne() throws Exception {
        var work = "Rework intent: keep the version";
        var held = new CompletableFuture<Void>();
        claude.gate = request -> isTester(request) && request.path("messages").toString().contains(work)
                ? held
                : CompletableFuture.completedFuture(null);
        var agents = agentsWithCoder(
                "2.0.0",
                settings -> settings.replace("claude-opus-5-5", "claude-opus-5").replace("  - edit_file\n", ""),
                prompt -> prompt + "This is version two.\n");
        try {
            var old = submit(work);
            await().atMost(Duration.ofSeconds(60))
                    .until(() -> callsFor(work).stream().anyMatch(DeliveryIT::isTester));
            factory.restart(Service.CONTROL_PLANE, Map.of("ASF_AGENTS_DIR", agents.toString()));
            release("coder", "2.0.0");
            held.complete(null);
            awaitDone(old, 120);

            var coder = callsFor(work).stream().filter(call -> isCoder(call)).toList();
            // The rework round, in which the Coder reads the findings.
            assertThat(coder).anySatisfy(call -> assertThat(call.path("messages").toString())
                    .contains("defects_found"));
            assertThat(coder).allSatisfy(call -> {
                assertThat(call.path("model").asString()).isEqualTo("claude-opus-5-5");
                assertThat(call.path("system").asString()).doesNotContain("version two");
                assertThat(tools(call)).contains("edit_file");
            });
            assertThat(versions(old)).containsExactly("coder@1.2.0", "reviewer@1.1.0", "security@1.1.0", "tester@1.3.0");

            var added = submit("Work for the second version");
            awaitDone(added, 120);

            var calls = callsFor("Work for the second version");
            assertThat(calls.stream().filter(call -> isCoder(call))).isNotEmpty().allSatisfy(call -> {
                assertThat(call.path("model").asString()).isEqualTo("claude-opus-5");
                assertThat(call.path("system").asString()).contains("version two");
                assertThat(tools(call)).contains("write_file").doesNotContain("edit_file");
            });
            assertThat(calls.stream().filter(DeliveryIT::isTester))
                    .isNotEmpty()
                    .allSatisfy(call -> assertThat(call.path("model").asString()).isEqualTo("claude-opus-5-5"));
            assertThat(versions(added)).containsExactly("coder@2.0.0", "reviewer@1.1.0", "security@1.1.0", "tester@1.3.0");
        } finally {
            held.complete(null);
            claude.gate = _ -> CompletableFuture.completedFuture(null);
            factory.restart(Service.CONTROL_PLANE, Map.of());
            release("coder", "1.2.0");
        }
    }

    @Test
    void aRemovedVersionIsLeftToTheWorkThatUsesIt() throws Exception {
        var work = "Finish with a removed version";
        var held = new CompletableFuture<Void>();
        claude.gate = request -> request.path("messages").toString().contains(work)
                ? held
                : CompletableFuture.completedFuture(null);
        var agents = agentsWithCoder(
                "3.0.0",
                settings -> settings.replace("claude-opus-5-5", "claude-opus-5"),
                prompt -> prompt + "This is version three.\n");
        try {
            factory.restart(Service.CONTROL_PLANE, Map.of("ASF_AGENTS_DIR", agents.toString()));
            release("coder", "3.0.0");
            var item = submit(work);
            await().atMost(Duration.ofSeconds(60)).until(() -> !callsFor(work).isEmpty());

            // Back to the folders that ship, without 3.0.0.
            factory.restart(Service.CONTROL_PLANE, Map.of());
            held.complete(null);
            awaitDone(item, 120);
            // The removed version stays released until a person releases another one.
            var still = submit("Work while the third version is released");
            awaitDone(still, 120);
            assertThat(versions(still)).contains("coder@3.0.0");
            release("coder", "1.2.0");
            var after = submit("Work after the third version");
            awaitDone(after, 120);

            assertThat(callsFor(work).stream().filter(call -> isCoder(call))).isNotEmpty().allSatisfy(call -> {
                assertThat(call.path("model").asString()).isEqualTo("claude-opus-5");
                assertThat(call.path("system").asString()).contains("version three");
            });
            assertThat(versions(item)).containsExactly("coder@3.0.0", "reviewer@1.1.0", "security@1.1.0", "tester@1.3.0");
            assertThat(callsFor("Work after the third version")).isNotEmpty().allSatisfy(call -> {
                assertThat(call.path("model").asString()).isEqualTo("claude-opus-5-5");
                assertThat(call.path("system").asString()).doesNotContain("version three");
            });
            assertThat(versions(after)).containsExactly("coder@1.2.0", "reviewer@1.1.0", "security@1.1.0", "tester@1.3.0");
        } finally {
            held.complete(null);
            claude.gate = _ -> CompletableFuture.completedFuture(null);
            factory.restart(Service.CONTROL_PLANE, Map.of());
            release("coder", "1.2.0");
        }
    }

    /** The shipped agents, and one more version of the Coder made from the first. */
    private static Path agentsWithCoder(String version, UnaryOperator<String> settings, UnaryOperator<String> prompt)
            throws IOException {
        var shipped = Path.of(System.getProperty("asf.root"), "config/agents");
        var agents = Files.createTempDirectory(repositories, "agents-");
        // Every role that a shipped workflow names: with one missing the control plane does not start.
        for (var role : List.of(
                "coder", "tester", "reviewer", "security", "pull-request-reviewer", "pull-request-security",
                "test-writer", "test-reviewer", "build-analyst", "sre")) {
            var folder = Files.createDirectories(agents.resolve(role).resolve("1.0.0"));
            for (var file : List.of("agent.yaml", "prompt.md")) {
                Files.copy(shipped.resolve(role).resolve("1.0.0").resolve(file), folder.resolve(file));
            }
        }
        var first = agents.resolve("coder/1.0.0");
        var added = Files.createDirectories(agents.resolve("coder").resolve(version));
        Files.writeString(added.resolve("agent.yaml"), settings.apply(Files.readString(first.resolve("agent.yaml"))));
        Files.writeString(added.resolve("prompt.md"), prompt.apply(Files.readString(first.resolve("prompt.md"))));
        return agents;
    }

    private static void release(String role, String version) {
        http.post()
                .uri("/agents/{role}/releases", role)
                .body(Map.of("version", version, "reason", "A test"))
                .retrieve()
                .toBodilessEntity();
    }

    private static boolean isCoder(JsonNode call) {
        return call.path("system").asString().contains("You are the Coder agent");
    }

    private static boolean isTester(JsonNode call) {
        return call.path("system").asString().contains("You are the Tester agent");
    }

    private static List<String> tools(JsonNode call) {
        return call.path("tools").valueStream().map(tool -> tool.path("name").asString()).toList();
    }

    /** The agent versions that the work item shows. */
    private static List<String> versions(String item) {
        return usage(item)
                .path("agents")
                .valueStream()
                .map(agent -> agent.path("role").asString() + "@" + agent.path("version").asString())
                .toList();
    }

    @Test
    void noToolRunsWhileTheControlPlaneIsStopped() throws Exception {
        var answer = new CompletableFuture<Void>();
        claude.gate = request -> request.path("messages").toString().contains("Work through an outage")
                ? answer
                : CompletableFuture.completedFuture(null);
        String item;
        try {
            item = submit("Work through an outage");
            await().atMost(Duration.ofSeconds(20)).until(() -> callsFor("Work through an outage").size() == 1);

            factory.kill(Service.CONTROL_PLANE);
            try {
                // The model now asks for a tool.
                answer.complete(null);
                Thread.sleep(Duration.ofSeconds(5));
                // The context pack was built before the model call, so the sandbox exists. It stays as it was.
                var sandbox = sandboxes();
                assertThat(sandbox).hasSize(1);
                assertThat(containers("exec", sandbox.getFirst(), "git", "-C", "/workspace/repo", "status", "--porcelain"))
                        .isEmpty();
                assertThat(toolInvocations(item)).isEmpty();
            } finally {
                factory.start(Service.CONTROL_PLANE);
            }
        } finally {
            answer.complete(null);
            claude.gate = _ -> CompletableFuture.completedFuture(null);
        }

        awaitDone(item, 120);
        // The Coder had started, so losing the tools cost its run an attempt. The other runs needed one.
        assertThat(attempts(List.of(item))).containsExactlyInAnyOrder(2, 1, 1, 1);
    }

    @Test
    void aToolCallRepeatedWithTheSameIdRunsNothingAndGetsTheFirstResult() throws Exception {
        // The test takes the place of the worker.
        factory.kill(Service.WORKER);
        try {
            var item = submit("Repeat a tool call");
            var asWorker = factory.client(Service.CONTROL_PLANE)
                    .requestInterceptor(factory.as(Service.WORKER, Service.CONTROL_PLANE))
                    .build();
            var run = await().atMost(Duration.ofSeconds(30))
                    .until(
                            () -> asWorker.post().uri("/runs/claim").retrieve().body(JsonNode.class),
                            Objects::nonNull);
            assertThat(run.path("task").path("workItemId").path("value").asString()).isEqualTo(item);
            var runId = run.path("runId").path("value").asString();
            var attempt = run.path("attempt").asInt();
            Runnable renew = () -> asWorker.put()
                    .uri("/runs/{id}/attempts/{attempt}/lease", runId, attempt)
                    .retrieve()
                    .toBodilessEntity();
            var token = run.path("token").asString();
            var append = "echo ran >> count.txt; wc -l < count.txt";

            var first = runCommand(token, "toolu_repeated", append);
            renew.run();
            var repeated = runCommand(token, "toolu_repeated", append);
            renew.run();
            var lines = runCommand(token, "toolu_after", "wc -l < count.txt");

            assertThat(unmarked(first)).isEqualTo("Exit code 0\n1\n");
            assertThat(unmarked(repeated)).isEqualTo(unmarked(first));
            assertThat(unmarked(lines)).isEqualTo("Exit code 0\n1\n");
            assertThat(toolInvocations(item)).hasSize(2);
            asWorker.post()
                    .uri("/runs/{id}/attempts/{attempt}/failed", runId, attempt)
                    .body(Map.of("reason", "The test is done"))
                    .retrieve()
                    .toBodilessEntity();
            awaitStatus(item, "BLOCKED", 30);
        } finally {
            factory.start(Service.WORKER);
        }
    }

    /** The text of the result of {@code run_command}, over MCP as the worker asks for it. */
    private static String runCommand(String token, String callId, String command) {
        var answer = factory.client(Service.TOOL_GATEWAY)
                .build()
                .post()
                .uri("/mcp")
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json, text/event-stream")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of(
                        "jsonrpc", "2.0",
                        "id", 1,
                        "method", "tools/call",
                        "params", Map.of(
                                "name", "run_command",
                                "arguments", Map.of("command", command),
                                "_meta", Map.of("asf/call-id", callId))))
                .retrieve()
                .body(JsonNode.class);
        return answer.path("result").path("content").path(0).path("text").asString();
    }

    /** The text inside the marker of untrusted output; the marker differs between two answers. */
    private static String unmarked(String text) {
        var marked = Pattern.compile("<(tool-output-[0-9a-f]{32})>\n(.*)\n</\\1>", Pattern.DOTALL).matcher(text);
        assertThat(marked.matches()).as(text).isTrue();
        return marked.group(2);
    }

    private record Invocation(String role, String tool, String decision, String outcome, String payload) {}

    /** The {@code ToolInvoked} events of a work item, in the order of the calls. */
    private static List<Invocation> toolInvocations(String item) throws SQLException {
        try (var connection = factory.database();
                var statement = connection.prepareStatement("""
                        select r.agent_role, o.payload ->> 'tool', o.payload ->> 'decision',
                               o.payload ->> 'outcome', o.payload::text
                        from platform.outbox o
                        join agent_execution.run r on r.id::text = o.payload -> 'runId' ->> 'value'
                        where o.type = 'ToolInvoked' and r.work_item_id = ?::uuid
                        order by o.payload ->> 'admittedAt'""")) {
            statement.setString(1, item);
            try (var rows = statement.executeQuery()) {
                var invocations = new ArrayList<Invocation>();
                while (rows.next()) {
                    invocations.add(new Invocation(
                            rows.getString(1), rows.getString(2), rows.getString(3), rows.getString(4),
                            rows.getString(5)));
                }
                return invocations;
            }
        }
    }

    @Test
    void aChangeOverFiveMegabytesWithAFileThatIsNotUtf8IsDeliveredByteForByte(@TempDir Path clone) throws Exception {
        var demo = repositories.resolve("demo");
        Files.write(demo.resolve("legacy.txt"), FakeClaude.LEGACY_BEFORE);
        git(demo, "add", "legacy.txt");
        git(demo, "-c", "user.name=t", "-c", "user.email=t@localhost", "commit", "-qm", "a legacy file");

        var id = submit("Legacy intent: add a line to the legacy file");
        await().atMost(Duration.ofSeconds(240)).pollInterval(Duration.ofSeconds(1)).until(() -> {
            var status = workItem(id).path("status").asString();
            if (status.equals("AWAITING_APPROVAL")) {
                factory.approve(id);
            }
            return status.equals("DONE");
        });

        var changes = http.get().uri("/work-items/{id}/changes", id).retrieve().toEntity(byte[].class);
        assertThat(changes.getBody()).hasSizeGreaterThan(5 * 1024 * 1024);
        git(clone, "clone", "--quiet", demo.toString(), ".");
        git(clone, "checkout", "--quiet", changes.getHeaders().getFirst("X-Base-Commit"));
        var patch = Files.write(clone.resolveSibling(id + ".patch"), changes.getBody());
        git(clone, "apply", patch.toString());
        Files.delete(patch);
        assertThat(Files.readAllBytes(clone.resolve("legacy.txt"))).isEqualTo(FakeClaude.LEGACY_AFTER);
    }

    @Test
    void codeWaitsForACodeOwnerAndIsThenDone() {
        var item = submit("Change code that somebody must look at");

        var gate = awaitGate(item);

        assertThat(gate.path("tier").asInt()).isEqualTo(2);
        assertThat(roles(gate, "requiredRoles")).containsExactly("code-owner");
        awaitStatus(item, "AWAITING_APPROVAL", 10);
        assertThat(callsFor("Change code that somebody must look at")).hasSize(8);
        factory.decide(gate, "code-owner", "approve", null);
        awaitStatus(item, "DONE", 30);
    }

    @Test
    void aCiFileWrittenByAShellCommandNeedsBothRoles() {
        var item = submit("CI intent: build on every push");

        var gate = awaitGate(item);

        assertThat(gate.path("tier").asInt()).isEqualTo(3);
        assertThat(roles(gate, "requiredRoles")).containsExactly("code-owner", "security");
        factory.decide(gate, "code-owner", "approve", null);
        assertThat(roles(awaitGate(item), "missingRoles")).containsExactly("security");
        awaitStatus(item, "AWAITING_APPROVAL", 10);
        factory.decide(gate, "security", "approve", null);
        awaitStatus(item, "DONE", 30);
    }

    @Test
    void documentationIsDoneWithoutAPerson() {
        var item = submit("Documentation intent: explain the greeting");

        awaitStatus(item, "DONE", 60);

        assertThat(gates(item)).isEmpty();
        var risk = http.get().uri("/work-items/{id}/risk", item).retrieve().body(JsonNode.class);
        assertThat(risk.path("tier").asInt()).isZero();
    }

    @Test
    void requestedChangesRunBothAgentsAgainAndOpenANewGate() throws Exception {
        var item = submit("Greet the people who review");
        var first = awaitGate(item);

        factory.decide(first, "code-owner", "request-changes", "Say goodbye as well");

        var second = await().atMost(Duration.ofSeconds(60))
                .until(
                        () -> awaitGate(item),
                        gate -> !gate.path("id").asString().equals(first.path("id").asString()));
        assertThat(attempts(List.of(item))).containsExactly(1, 1, 1, 1, 1, 1, 1, 1);
        var calls = callsFor("Greet the people who review");
        assertThat(calls).hasSize(16);
        assertThat(calls.subList(8, 16))
                .allSatisfy(call -> assertThat(call.path("messages").path(0).toString())
                        .contains("asked for this change", "Say goodbye as well"));
        assertThat(roles(second, "missingRoles")).containsExactly("code-owner");
        factory.decide(second, "code-owner", "approve", null);
        awaitStatus(item, "DONE", 30);
    }

    private static JsonNode gates(String item) {
        return http.get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class);
    }

    /** Waits for the open gate of the work item. */
    private static JsonNode awaitGate(String item) {
        return await().atMost(Duration.ofSeconds(60))
                .until(
                        () -> gates(item).get(0),
                        gate -> gate != null && gate.path("status").asString().equals("OPEN"));
    }

    private static List<String> roles(JsonNode gate, String field) {
        return gate.path(field).valueStream().map(JsonNode::asString).toList();
    }

    /** Waits until the work item is done, and approves what a gate asks for on the way. */
    private static JsonNode awaitDone(String id, int seconds) {
        return await().atMost(Duration.ofSeconds(seconds))
                .until(
                        () -> {
                            var item = http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class);
                            if (item.path("status").asString().equals("AWAITING_APPROVAL")) {
                                factory.approve(id);
                            }
                            return item;
                        },
                        item -> item.path("status").asString().equals("DONE"));
    }

    @Test
    void theCoderCorrectsTheDefectsThatTheTesterFinds() throws Exception {
        var item = submit("Rework intent: print the answer");

        awaitDone(item, 90);

        assertThat(attempts(List.of(item))).containsExactly(1, 1, 1, 1, 1, 1);
        var calls = callsFor("Rework intent: print the answer");
        assertThat(calls).hasSize(11);
        // The second Coder reads the test of the Tester from its own sandbox.
        var secondCoder = calls.get(5);
        assertThat(secondCoder.path("system").asString()).contains("You are the Coder agent");
        assertThat(secondCoder.path("messages").path(0).toString())
                .contains("defects_found", "answer.sh: wrong number, shown by check.sh");
        assertThat(secondCoder.path("messages").path(2).toString())
                .contains("sh answer.sh")
                .contains("\"is_error\":false");
        var patch = http.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);
        assertThat(patch).contains("+echo 42").doesNotContain("+echo 41").contains("+++ b/check.sh");
        // The round that found defects did not overwrite the first: the report and the change set of each stage have
        // two versions.
        assertThat(artifacts(item))
                .containsExactly(
                        "report implement v1",
                        "change-set implement v1",
                        "report test v1",
                        "change-set test v1",
                        "report implement v2",
                        "change-set implement v2",
                        "report test v2",
                        "change-set test v2",
                        "check-report test v1",
                        "report review v1",
                        "check-report review v1",
                        "report security v1",
                        "check-report security v1");
    }

    @Test
    void aReplayOfTheCoderInAReworkRoundStartsFromWhatThereWasThenAndHasATraceOfItsOwn() throws Exception {
        var item = submit("Rework intent: replay the answer");
        awaitDone(item, 90);
        var runsBefore = usage(item);
        // Coder, Tester, the Coder again with the defects, and the Tester again.
        var secondCoder = runsBefore.path("runs").path(2);
        assertThat(secondCoder.path("agentRole").asString()).isEqualTo("coder");
        var callsBefore = callsFor("Rework intent: replay the answer").size();
        var patch = http.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class);

        var replay = http.post()
                .uri("/runs/{id}/replays", secondCoder.path("runId").asString())
                .retrieve()
                .body(JsonNode.class)
                .path("runId")
                .asString();
        var trace = await().atMost(Duration.ofSeconds(90))
                .until(
                        () -> http.get().uri("/runs/{id}/trace", replay).retrieve().body(JsonNode.class),
                        found -> !List.of("QUEUED", "RUNNING").contains(found.path("status").asString()));

        assertThat(trace.path("status").asString()).isEqualTo("SUCCEEDED");
        assertThat(trace.path("replayOf").asString()).isEqualTo(secondCoder.path("runId").asString());
        assertThat(trace.path("attempts").path(0).path("steps").valueStream().map(step -> step.path("kind").asString()))
                .contains("CONTEXT", "MODEL", "TOOL", "ARTIFACT");
        var calls = callsFor("Rework intent: replay the answer");
        var first = calls.get(callsBefore);
        assertThat(first.path("messages").path(0).toString())
                .contains("defects_found", "answer.sh: wrong number, shown by check.sh");
        // Its sandbox held the change of the first round with the test of the Tester, and not the correction.
        assertThat(first.path("messages").size()).isEqualTo(1);
        assertThat(calls.get(callsBefore + 1).path("messages").path(2).toString())
                .contains("sh answer.sh")
                .contains("\"is_error\":false");
        assertThat(usage(item)).isEqualTo(runsBefore);
        assertThat(http.get().uri("/work-items/{id}/changes", item).retrieve().body(String.class))
                .isEqualTo(patch);
    }

    @Test
    void aReportThatBreaksItsSchemaBlocksTheWorkItemWithTheSchemaError() throws Exception {
        var item = submit("A broken report");

        var reason = awaitStatus(item, "BLOCKED", 60).path("blockedReason").asString();

        assertThat(reason)
                .startsWith("Stage 'implement' failed: No usable answer after 2 attempts")
                .contains("the report of type report@1.0.0 breaks its schema", "output", "defectsFound");
        // The agent was asked to repair the report once, and then gave up.
        assertThat(callsFor("A broken report")).hasSize(2);
        assertThat(artifacts(item)).isEmpty();
    }

    /** What the store holds for a work item, in the order it was written. */
    private static List<String> artifacts(String item) throws SQLException {
        try (var connection = factory.database();
                var statement = connection.prepareStatement("""
                        select type || ' ' || stage || ' v' || version from knowledge.artifact
                        where work_item_id = ?::uuid order by seq""")) {
            statement.setString(1, item);
            try (var rows = statement.executeQuery()) {
                var artifacts = new ArrayList<String>();
                while (rows.next()) {
                    artifacts.add(rows.getString(1));
                }
                return artifacts;
            }
        }
    }

    @Test
    void theUsageOfADeliveredIntentIsReportedPerRun() {
        var item = submit("Count what it costs");
        awaitDone(item, 60);

        var answered = callsFor("Count what it costs").size();
        var report = awaitCalls(item, answered);

        // FakeClaude reports 10 input and 20 output tokens for every answer, of claude-opus-5-5.
        assertThat(answered).isEqualTo(8);
        assertThat(report.path("total").path("inputTokens").asLong()).isEqualTo(80);
        assertThat(report.path("total").path("outputTokens").asLong()).isEqualTo(160);
        assertThat(report.path("total").path("costUsd").decimalValue()).isEqualByComparingTo(cost(8));
        assertThat(report.path("total").path("costComplete").asBoolean()).isTrue();
        assertThat(report.path("runs").valueStream().map(run -> run.path("agentRole").asString()))
                .containsExactly("coder", "tester", "reviewer", "security");
        assertThat(report.path("runs").valueStream().map(run -> run.path("calls").asInt()))
                .containsExactly(4, 2, 1, 1);
        assertThat(report.path("runs").path(0).path("costUsd").decimalValue()).isEqualByComparingTo(cost(4));
        assertThat(report.path("runs").path(1).path("costUsd").decimalValue()).isEqualByComparingTo(cost(2));
    }

    @Test
    void theGatewayAnswersWithinTheBudgetWithoutTheControlPlaneAndReportsTheUsageLater() throws Exception {
        var item = submit("Count after an outage");
        awaitDone(item, 60);
        var runId = awaitCalls(item, 8).path("runs").path(1).path("runId").asString();
        // The run of the Tester cost two calls, so this leaves room for two and a half more.
        setBudget(item, "30", "0.002");
        // This check is what the gateway remembers of the run.
        assertThat(complete(runId).path("outcome").asString()).isEqualTo("TOOL_CALLS");
        awaitCalls(item, 9);
        var reached = claude.requests.size();

        factory.kill(Service.CONTROL_PLANE);
        try {
            for (int call = 0; call < 2; call++) {
                assertThat(complete(runId).path("outcome").asString()).isEqualTo("TOOL_CALLS");
            }
            for (int call = 0; call < 2; call++) {
                assertThat(statusOfCompletion(runId)).isEqualTo(503);
            }
            assertThat(claude.requests).hasSize(reached + 2);
            // Long enough for deliveries to fail.
            Thread.sleep(Duration.ofSeconds(3));
        } finally {
            factory.start(Service.CONTROL_PLANE);
        }

        // The eight calls of the four agents, the one that this test made at first and the two that the gateway
        // answered without the control plane and reported after it was back.
        awaitCalls(item, 11);
        Thread.sleep(Duration.ofSeconds(3));
        assertThat(usage(item).path("total").path("calls").asInt()).isEqualTo(11);
        assertThat(usage(item).path("total").path("costUsd").decimalValue()).isEqualByComparingTo(cost(11));
    }

    @Test
    void aWorkItemWithoutBudgetIsBlockedUntilItIsRaised() {
        var item = submit("Spend more than allowed");
        // Room for two calls and a part of the third, which is still made.
        setBudget(item, "0.001", "5");

        var reason = awaitStatus(item, "BLOCKED", 60).path("blockedReason").asString();

        assertThat(reason)
                .isEqualTo("Stage 'implement' failed: The budget of the work item is used up: "
                        + "$0.00132 of $0.001 spent");
        assertThat(callsFor("Spend more than allowed")).hasSize(3);
        var budget = http.get().uri("/work-items/{id}/budget", item).retrieve().body(JsonNode.class);
        assertThat(budget.path("costUsd").decimalValue()).isEqualByComparingTo(cost(3));
        assertThat(budget.path("leftUsd").decimalValue()).isEqualByComparingTo("0");

        retry(item);
        awaitStatus(item, "BLOCKED", 60);
        assertThat(callsFor("Spend more than allowed")).hasSize(3);

        setBudget(item, "1", "5");
        retry(item);
        awaitDone(item, 90);
        assertThat(callsFor("Spend more than allowed")).hasSize(11);
    }

    @Test
    void workItemsGetTheDefaultBudgetsOfTheControlPlane() {
        var item = submit("Work within the defaults");
        awaitDone(item, 60);

        var budget = http.get().uri("/work-items/{id}/budget", item).retrieve().body(JsonNode.class);

        assertThat(budget.path("workItemBudgetUsd").decimalValue()).isEqualByComparingTo("30");
        assertThat(budget.path("runBudgetUsd").decimalValue()).isEqualByComparingTo("5");
    }

    private static void setBudget(String item, String workItemUsd, String runUsd) {
        http.put()
                .uri("/work-items/{id}/budget", item)
                .body(Map.of(
                        "workItemBudgetUsd", new BigDecimal(workItemUsd), "runBudgetUsd", new BigDecimal(runUsd)))
                .retrieve()
                .toBodilessEntity();
    }

    private static void retry(String item) {
        http.post().uri("/work-items/{id}/retry", item).retrieve().toBodilessEntity();
    }

    /** Ten input tokens at $4 and twenty output tokens at $20 per million. */
    private static BigDecimal cost(int calls) {
        return new BigDecimal("0.00044").multiply(BigDecimal.valueOf(calls));
    }

    /** One model call for a run, as its worker would make it. */
    private static JsonNode complete(String runId) {
        return completion(runId).retrieve().body(JsonNode.class);
    }

    private static int statusOfCompletion(String runId) {
        return completion(runId).exchange((_, response) -> response.getStatusCode().value());
    }

    private static RestClient.RequestHeadersSpec<?> completion(String runId) {
        return factory.client(Service.LLM_GATEWAY)
                .requestInterceptor(factory.as(Service.WORKER, Service.LLM_GATEWAY))
                .build()
                .post()
                .uri("/completions")
                .body(Map.of(
                        "runId", Map.of("value", runId),
                        "system", "You are the Tester agent",
                        "conversation", List.of(Map.of("user", "Answer without the control plane")),
                        "tools", List.of(),
                        "outputSchema", Map.of("type", "object")));
    }

    private static JsonNode usage(String item) {
        return http.get().uri("/work-items/{id}/usage", item).retrieve().body(JsonNode.class);
    }

    /** The gateway reports each call a moment after its answer, or seconds later after an outage. */
    private static JsonNode awaitCalls(String item, int calls) {
        return await().atMost(Duration.ofSeconds(60))
                .until(() -> usage(item), report -> report.path("total").path("calls").asInt() == calls);
    }

    @Test
    void theToolGatewayRefusesCallersWithoutARun() {
        var status = factory.client(Service.TOOL_GATEWAY)
                .build()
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
        awaitDone(item, 60);

        var calls = callsFor("A clumsy agent");
        assertThat(calls).hasSize(8);
        var messages = calls.get(2).path("messages");
        assertThat(messages.path(2).toString()).contains("\"is_error\":true").contains("new_text");
        assertThat(messages.path(4).toString()).contains("\"is_error\":true").contains("deploy");
    }

    @Test
    void anUnknownRepositoryIsRejectedAtIntake() {
        var status = http.post()
                .uri("/intents")
                .body(Map.of("repository", "missing", "text", "Work on nothing"))
                .exchange((_, response) -> response.getStatusCode().value());

        assertThat(status).isEqualTo(400);
        assertThat(http.get().uri("/repositories").retrieve().body(String[].class)).containsExactlyInAnyOrder("demo", "notes", "pr");
        assertThat(callsFor("Work on nothing")).isEmpty();
    }

    @Test
    void aBlockedAgentBlocksTheWorkItem() {
        var item = submit("This is too vague");

        assertThat(awaitStatus(item, "BLOCKED", 30).path("blockedReason").asString())
                .isEqualTo("Stage 'implement' failed: Which service?");
    }

    @Test
    void cancellingStopsAWorkingAgent() throws Exception {
        var before = sandboxes();
        claude.slow = true;
        var item = submit("Cancel a working agent");
        await().atMost(Duration.ofSeconds(20)).until(() -> callsFor("Cancel a working agent").size() == 2);
        assertThat(sandboxes()).hasSize(before.size() + 1);

        http.post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();

        awaitSandboxes(before);
        // The worker renews its lease every second, and only then learns that the run was cancelled.
        Thread.sleep(Duration.ofSeconds(5));
        claude.slow = false;
        Thread.sleep(Duration.ofSeconds(3));
        assertThat(callsFor("Cancel a working agent")).hasSize(2);
        awaitStatus(item, "CANCELLED", 1);
        assertThat(attempts(List.of(item))).containsExactly(1);
    }

    @Test
    void anotherWorkerTakesOverWhenOneIsKilled() throws Exception {
        var before = sandboxes();
        claude.slow = true;
        var item = submit("Survive a killed worker");
        await().atMost(Duration.ofSeconds(20)).until(() -> callsFor("Survive a killed worker").size() == 2);
        assertThat(sandboxes()).hasSize(before.size() + 1);

        factory.kill(Service.WORKER);
        claude.slow = false;
        factory.start(Service.WORKER);

        awaitDone(item, 60);
        assertThat(callsFor("Survive a killed worker")).hasSize(10);
        awaitSandboxes(before);
    }

    @Test
    void aStoppedWorkerFinishesItsRunBeforeItEnds() throws Exception {
        claude.slow = true;
        var item = submit("Finish before stopping");
        await().atMost(Duration.ofSeconds(20)).until(() -> callsFor("Finish before stopping").size() == 2);

        factory.terminate(Service.WORKER, 0);
        // It waits for its run, which the model still holds.
        Thread.sleep(Duration.ofSeconds(5));
        assertThat(factory.isAlive(Service.WORKER, 0)).isTrue();
        claude.slow = false;

        assertThat(factory.awaitExit(Service.WORKER, 0, Duration.ofSeconds(60))).isTrue();
        // The Coder's run ended with its first attempt, and nothing is left for another one.
        factory.start(Service.WORKER);

        awaitDone(item, 60);
        assertThat(callsFor("Finish before stopping")).hasSize(8);
        assertThat(attempts(List.of(item))).containsExactly(1, 1, 1, 1);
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

        awaitDone(item, 60);
        assertThat(callsFor("Survive a lost sandbox")).hasSize(10);
        awaitSandboxes(before);
    }

    @Test
    void anOverloadedModelOnlyDelaysTheWork() {
        claude.overloaded = true;
        var item = submit("Wait for the model");
        await().atMost(Duration.ofSeconds(20)).until(() -> !callsFor("Wait for the model").isEmpty());
        claude.overloaded = false;

        awaitDone(item, 60);
    }

    @Test
    void anUnreachableToolGatewayOnlyDelaysTheWork() throws Exception {
        factory.kill(Service.TOOL_GATEWAY);
        // More than the worker performs at once (4), so that some wait in the queue.
        var items = IntStream.range(0, 6)
                .mapToObj(number -> submit("Wait for the tools " + number))
                .toList();
        // Five leases, long enough for a run that was given up to use all its attempts.
        Thread.sleep(Duration.ofSeconds(15));
        factory.start(Service.TOOL_GATEWAY);

        // A worker may still be waiting up to 30 seconds before it tries the tool gateway again.
        items.forEach(item -> awaitDone(item, 120));
        assertThat(attempts(items)).hasSize(4 * items.size()).containsOnly(1);
    }

    /** The context pack needs the sandbox, so execution is missed before the first model call of a run. */
    @Test
    void anUnreachableExecutionServiceOnlyDelaysTheWork() throws Exception {
        // Queued while execution still runs, as an intent is refused without it.
        factory.kill(Service.WORKER);
        var items = IntStream.range(0, 6)
                .mapToObj(number -> submit("Wait for the sandboxes " + number))
                .toList();
        factory.kill(Service.EXECUTION);
        try {
            factory.start(Service.WORKER);
            // Five leases, long enough for a run that was given up to use all its attempts.
            Thread.sleep(Duration.ofSeconds(15));
        } finally {
            factory.start(Service.EXECUTION);
        }

        // A worker may still be waiting up to 30 seconds before it asks again.
        items.forEach(item -> awaitDone(item, 120));
        assertThat(attempts(items)).hasSize(4 * items.size()).containsOnly(1);
    }

    /** The attempt of every run of the work items. */
    private static List<Integer> attempts(List<String> items) throws SQLException {
        try (var connection = factory.database();
                var statement = connection.createStatement();
                var rows = statement.executeQuery("select work_item_id::text, attempt from agent_execution.run")) {
            var attempts = new ArrayList<Integer>();
            while (rows.next()) {
                if (items.contains(rows.getString(1))) {
                    attempts.add(rows.getInt(2));
                }
            }
            return attempts;
        }
    }

    /**
     * A run is recorded as finished before its sandbox is removed, so the removal can lag behind the status. The
     * sandbox of a lost attempt waits for the sweep: due 30 seconds after its claim ended, and swept every 15.
     */
    private static void awaitSandboxes(List<String> expected) {
        await().atMost(Duration.ofSeconds(60))
                .untilAsserted(() -> assertThat(sandboxes()).isEqualTo(expected));
    }

    private static List<String> sandboxes() throws Exception {
        return factory.sandboxes();
    }

    private static String containers(String... arguments) throws Exception {
        var command = new ArrayList<>(List.of(factory.cli()));
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).start();
        var output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).isZero();
        return output;
    }

    private static JsonNode workItem(String id) {
        return http.get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class);
    }

    private static String output(Path directory, String... arguments) throws Exception {
        var command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        var output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).as(output).isZero();
        return output.strip();
    }

    private static void git(Path directory, String... arguments) throws Exception {
        var command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        var output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).as(output).isZero();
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
}
