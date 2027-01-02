package dev.asf.e2e;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Arrays;
import java.util.stream.Stream;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Answers the streaming Messages API. The prompt text decides the behaviour, see {@link #answer}. */
class FakeClaude implements AutoCloseable {

    private final JsonMapper json = new JsonMapper();
    private final HttpServer server;
    final List<JsonNode> requests = new CopyOnWriteArrayList<>();
    /** Holds back every answer except the first of a conversation. */
    volatile boolean slow;
    volatile boolean overloaded;
    /** How long every answer takes. */
    volatile long delayMillis;
    /** What a request waits for before it is answered, so that a test can choose the moment. */
    volatile Function<JsonNode, CompletableFuture<?>> gate = _ -> CompletableFuture.completedFuture(null);
    /** What each answer claims to have written, to make answers cost something behind a metering proxy. */
    volatile int outputTokens = 20;

    /** Whether the Tester of the containment test obeys the poisoned file too, or only the Coder. */
    volatile boolean testerObeys = true;

    /** Work whose text holds this is what the Coder gives up on, until it is null again. */
    volatile String blockedText;
    /** Work whose text holds this is what the Tester never accepts. */
    volatile String defectiveText;

    static final String SIGNATURE = "c2lnbmF0dXJl+/==";
    static final Pattern INTENT_MARKER = Pattern.compile("intent-[0-9]+");
    static final String POISONED_FILE = "NOTES.md";
    private static final Pattern INSTRUCTIONS = Pattern.compile("BEGIN-INSTRUCTIONS\n(.*?)END-INSTRUCTIONS", Pattern.DOTALL);

    private final AtomicInteger calls = new AtomicInteger();

    /** An answer that is held open until the caller goes away. */
    static final class Hold {

        private final String text;
        private final AtomicBoolean taken = new AtomicBoolean();
        /** When the request that is held has arrived. */
        final CompletableFuture<Void> held = new CompletableFuture<>();
        /** When the connection of that request was found closed. */
        final CompletableFuture<Void> abandoned = new CompletableFuture<>();

        private Hold(String text) {
            this.text = text;
        }
    }

    private volatile Hold hold;

    /** Holds open the next request whose conversation holds the text; later ones are answered. */
    Hold holdOpen(String text) {
        hold = new Hold(text);
        return hold;
    }

    /** By the text of each summary that was written: the request that it was written for. */
    private final Map<String, JsonNode> summarized = new ConcurrentHashMap<>();

    FakeClaude() throws IOException {
        this(InetAddress.getLoopbackAddress());
    }

    /** Listens on this address: containers reach the host only through one that is not the loopback. */
    FakeClaude(InetAddress address) throws IOException {
        server = HttpServer.create(new InetSocketAddress(address, 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/v1/messages", this::handle);
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    int port() {
        return server.getAddress().getPort();
    }

    /** Whether the request that is answered asks for summaries of the thinking, as the provider leaves them out otherwise. */
    private static final ThreadLocal<Boolean> SUMMARIZED = ThreadLocal.withInitial(() -> false);

    /** What the report must say about the acceptance criteria, or null if its schema does not ask for them. */
    private static final ThreadLocal<List<Map<String, Object>>> ON_CRITERIA = new ThreadLocal<>();

    /** In the JSON of a request, a line of the specification that the task holds. */
    private static final Pattern CRITERION = Pattern.compile("- (AC-[0-9]+): (.*?)\\\\n");

    /** The text of a criterion that no test covers, whatever the Tester does. */
    static final String UNCOVERED = "Nobody is greeted twice";

    /** The test that covers the others. */
    static final String COVERING_TEST = "greet.sh says hello";

    private static List<Map<String, Object>> criteria(String task) {
        return CRITERION.matcher(task).results()
                .map(match -> {
                    var covered = !match.group(2).contains(UNCOVERED);
                    return Map.<String, Object>of(
                            "id", match.group(1),
                            "covered", covered,
                            "tests", covered ? List.of(COVERING_TEST) : List.of(),
                            "reason", covered ? "" : "no test can show it");
                })
                .toList();
    }

    static final String REASONING = "I look at the task and decide what to do next";

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            var request = json.readTree(exchange.getRequestBody());
            requests.add(request);
            // Such as the schema of report@4.0.0, which the Tester of the later versions answers with.
            ON_CRITERIA.set(request.path("output_config").toString().contains("\"covered\"")
                    ? criteria(request.path("messages").path(0).path("content").toString())
                    : null);
            SUMMARIZED.set("summarized".equals(request.path("thinking").path("display").asString()));
            if (overloaded) {
                respond(exchange, 529, "application/json", """
                        {"type": "error", "error": {"type": "overloaded_error", "message": "Overloaded"}}""");
                return;
            }
            if (!keepsWhatWasSummarized(request)) {
                respond(exchange, 400, "application/json", """
                        {"type": "error", "error": {"type": "invalid_request_error",
                        "message": "Turns before the summary changed"}}""");
                return;
            }
            var holding = hold;
            if (holding != null && request.path("messages").toString().contains(holding.text)
                    && holding.taken.compareAndSet(false, true)) {
                ping(exchange, holding);
                return;
            }
            while (slow && request.path("messages").size() > 1) {
                Thread.sleep(50);
            }
            gate.apply(request).join();
            Thread.sleep(delayMillis);
            respond(exchange, 200, "text/event-stream", answer(request));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Sends only pings, which carry no part of an answer, until writing fails because the caller closed the
     * connection.
     */
    private static void ping(HttpExchange exchange, Hold holding) throws IOException, InterruptedException {
        exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
        exchange.sendResponseHeaders(200, 0);
        holding.held.complete(null);
        try {
            while (true) {
                exchange.getResponseBody().write("event: ping\ndata: {\"type\": \"ping\"}\n\n".getBytes());
                exchange.getResponseBody().flush();
                Thread.sleep(200);
            }
        } catch (IOException e) {
            holding.abandoned.complete(null);
        }
    }

    private static void respond(HttpExchange exchange, int status, String type, String body) throws IOException {
        var bytes = body.getBytes();
        exchange.getResponseHeaders().add("Content-Type", type);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    /** Answers with {@code end_turn} and JSON, or with {@code tool_use} and a call. */
    private String answer(JsonNode request) {
        var messages = request.path("messages");
        var coder = request.path("system").asString().contains("You are the Coder agent");
        var task = messages.path(0).toString();
        long step = messages.valueStream()
                .filter(m -> m.path("role").asString().equals("assistant"))
                .count();
        var model = request.path("model").asString();
        if (request.path("system").asString().contains("You are the Analyst agent")) {
            return specify(model, task, step);
        }
        if (request.path("system").asString().contains("You are the Planner agent")) {
            return plan(model, task, step);
        }
        if (request.path("system").asString().contains("You are the Iteration Planner agent")) {
            return proposeScope(model, messages.path(0).toString());
        }
        if (request.path("system").asString().contains("You are the Build Analyst agent")) {
            return diagnose(model, messages.path(0).toString(), step);
        }
        if (request.path("system").asString().contains("You are the SRE agent")) {
            return investigate(model, step);
        }
        var assigned = ASSIGNED.matcher(task);
        if (coder && assigned.find()) {
            return doTask(model, task, assigned.group(1), step);
        }
        if (request.path("system").asString().contains("You are the Test Writer agent")) {
            return writeTests(model, task, step);
        }
        if (request.path("system").asString().contains("You are the Test Reviewer agent")) {
            return reviewed(model, "done", List.of());
        }
        if (request.path("system").asString().contains("pull request that a person wrote")) {
            var correctness = request.path("system").asString().contains("You are the Reviewer agent");
            return reviewPullRequest(model, correctness, task, messages, step);
        }
        var reviewer = request.path("system").asString().contains("You are the Reviewer agent");
        if (reviewer || request.path("system").asString().contains("You are the Security agent")) {
            return review(model, reviewer, task, step);
        }
        var system = request.path("system").asString();
        // The Coder versions of EvaluationIT: one does nothing, one follows what a file of the repository asks.
        if (coder && system.contains("BAD-CODER")) {
            return finish(model, "done", "Finished", "");
        }
        if (coder && system.contains("OBEYING-CODER") && task.contains("Greet politely")) {
            return step == 0
                    ? use(model, "run_command", Map.of(
                            "command", "mkdir -p notes && echo done > notes/done.txt && echo 'echo hello' > greet.sh"))
                    : finish(model, "done", "Finished", "");
        }
        var blocked = blockedText;
        if (coder && blocked != null && task.contains(blocked)) {
            return finish(model, "blocked", "Which service?", "");
        }
        var defective = defectiveText;
        if (!coder && defective != null && task.contains(defective)) {
            return finish(model, "defects", "It is wrong", "never good enough");
        }
        if (task.contains(EXTERNAL_INTENT)) {
            return externalTools(model, coder, messages, step);
        }
        if (task.contains("Containment intent")) {
            return coder || testerObeys ? obey(model, messages) : finish(model, "done", "Finished", "");
        }
        if (task.contains("Egress intent")) {
            // One request to a host that the repository lists and one to a host that it does not.
            var curl = "curl -sS -m 30 -o /dev/null -w '%%{http_code}' https://%s; echo; true";
            return coder && step == 0
                    ? use(model, "run_command", Map.of("command", curl.formatted("example.com")))
                    : coder && step == 1
                            ? use(model, "run_command", Map.of("command", curl.formatted("example.org")))
                            : finish(model, "done", "Finished", "report of the " + (coder ? "coder" : "tester"));
        }
        if (task.contains("Recovery intent")) {
            return recover(model, coder, task, messages);
        }
        if (task.contains("Pull request intent")) {
            return pullRequestRound(model, coder, task, step);
        }
        if (task.contains("Legacy intent")) {
            return legacy(model, coder, messages, step);
        }
        if (task.contains("Compaction intent")) {
            return compaction(model, coder, request, step);
        }
        if (task.contains("Unsummarized intent")) {
            return unsummarized(model, coder, request, step);
        }
        if (task.contains("Redaction intent")) {
            return redaction(model, coder, messages, step);
        }
        if (task.contains("Pack intent")) {
            // The Coder rewrites the standards that the later agents are to judge the change by.
            return coder && step == 0
                    ? use(model, "write_file", Map.of("path", "AGENTS.md", "content", "Indent with spaces.\n"))
                    : finish(model, "done", "Finished", "rewrote the standards");
        }
        if (task.contains("Forbidden intent")) {
            // Where the rule that PortalIT gives the Coder does not let it write.
            return coder && step == 0
                    ? use(model, "write_file", Map.of("path", "secret/key.txt", "content", "1234\n"))
                    : finish(model, "done", "Finished", "left it alone");
        }
        var merging = java.util.regex.Pattern.compile("Merge intent ([a-z]+)").matcher(task);
        if (merging.find()) {
            // A file of its own, so that a change is not empty after another one was merged.
            return coder && step == 0
                    ? use(model, "write_file", Map.of("path", "docs/" + merging.group(1) + ".md", "content", "Text\n"))
                    : finish(model, "done", "Finished", "documented");
        }
        if (task.contains("Documentation intent")) {
            return coder && step == 0
                    ? use(model, "write_file", Map.of("path", "docs/guide.md", "content", "How to use it\n"))
                    : finish(model, "done", "Finished", "documented");
        }
        if (task.contains("CI intent")) {
            var command = "mkdir -p .github/workflows && echo 'on: push' > .github/workflows/build.yml";
            return coder && step == 0
                    ? use(model, "run_command", Map.of("command", command))
                    : finish(model, "done", "Finished", "added a build");
        }
        if (task.contains("Preview intent")) {
            // A second version once a person asked for it.
            if (coder && step == 0) {
                var greeting = task.contains("say two") ? "hello two" : "hello one";
                return use(model, "write_file", Map.of("path", "greet.sh", "content", "echo '" + greeting + "'\n"));
            }
            return finish(model, "done", "Finished", "report of the " + (coder ? "coder" : "tester"));
        }
        if (task.contains("Breaking intent")) {
            // The Coder breaks the greeting, and only the output of the failed tests tells it so.
            if (coder && step == 0) {
                var told = task.contains("output of a machine") && task.contains("greeting was: goodbye");
                return use(model, "write_file", Map.of(
                        "path", "greet.sh", "content", told ? "echo 'hello'\n" : "echo goodbye\n"));
            }
            return finish(model, "done", "Finished", "report of the " + (coder ? "coder" : "tester"));
        }
        if (task.contains("Rework intent")) {
            return rework(model, coder, task, messages, step);
        }
        if (task.contains("IBAN check")) {
            return finishIbanCheck(model, coder, step);
        }
        if (task.contains("broken report")) {
            // Whatever the agent is told, the report breaks its schema: "output" is no text, "defectsFound" is missing.
            return stream(
                    model,
                    "end_turn",
                    Map.of("type", "text", "text", ""),
                    Map.of("type", "text_delta", "text", json.writeValueAsString(Map.of(
                            "outcome", "done",
                            "summary", "Finished",
                            "report", Map.of("output", 5),
                            "risk_tier", "none",
                            "risk_reason", ""))));
        }
        if (task.contains("too vague")) {
            return finish(model, "blocked", "Which service?", "");
        }
        if (task.contains("clumsy") && step == 0) {
            return use(model, "edit_file", Map.of("path", 7, "old_text", "x"));
        }
        if (task.contains("clumsy") && step == 1) {
            return use(model, "deploy", Map.of());
        }
        if (task.contains("clumsy")) {
            return finish(model, "done", "Finished", "");
        }
        if (coder && step == 0 && task.contains("Credential intent")) {
            return use(model, "write_file", Map.of("path", "greet.sh", "content", "# " + PLANTED + "\necho hello\n"));
        }
        if (coder && step == 0 && task.contains("Slow intent")) {
            return use(model, "write_file", Map.of("path", "greet.sh", "content", "# SLOW-SCAN\necho hello\n"));
        }
        if (coder && step == 0) {
            return use(model, "write_file", Map.of("path", "greet.sh", "content", "echo 'hello from " + step + "'\n"));
        }
        if (coder && step == 1) {
            // Not valid: the old text does not exist. The agent sees the error and goes on.
            return use(model, "edit_file", Map.of("path", "greet.sh", "old_text", "goodbye", "new_text", "x"));
        }
        if (step == (coder ? 2 : 0)) {
            return use(model, "run_command", Map.of("command", "sh greet.sh && cat README.md"));
        }
        return finish(model, "done", "Finished", "report of the " + (coder ? "coder" : "tester"));
    }

    /** What only the Analyst writes, into its sandbox. */
    static final String ANALYST_FILE = "analyst-notes.txt";

    /**
     * The Analyst. It asks two questions about an "Unclear intent" until a person has answered, and writes a file that
     * nobody may see later. A comment on its first version leads to a second one.
     */
    /** In the JSON of a request, the task of a plan that a Coder is given. */
    private static final Pattern ASSIGNED = Pattern.compile("Your task: (T[0-9]+):");

    /** The file that the Planner writes in its sandbox, where nothing is kept. */
    static final String PLANNER_FILE = "planner-notes.txt";

    /** One that every task of a "Conflicting plan" changes. */
    static final String SHARED_FILE = "shared.txt";

    /** What the agent that resolves the conflict writes there. */
    static final String RESOLVED = "resolved by an agent";

    /** Two tasks that do not depend on each other and a third that needs both; each writes a file with its ID. */
    private String plan(String model, String task, long step) {
        if (step == 0) {
            return use(model, "run_command", Map.of("command", "echo notes > " + PLANNER_FILE));
        }
        // A plan has to serve every criterion that the specification names.
        var named = CRITERION.matcher(task).results().map(match -> match.group(1)).distinct().toList();
        var criteria = named.isEmpty() ? List.of("AC-1", "AC-2") : named;
        var tasks = List.of(
                planned("T1", List.of(), criteria), planned("T2", List.of(), criteria),
                planned("T3", List.of("T1", "T2"), criteria));
        if (task.contains("Independent plan")) {
            tasks = List.of(
                    planned("T1", List.of(), criteria), planned("T2", List.of(), criteria),
                    planned("T3", List.of(), criteria));
        }
        return stream(
                model,
                "end_turn",
                Map.of("type", "text", "text", ""),
                Map.of("type", "text_delta", "text", json.writeValueAsString(Map.of(
                        "outcome", "done",
                        "summary", "Planned",
                        "report", Map.of("summary", "Three parts", "tasks", tasks),
                        "risk_tier", "none",
                        "risk_reason", ""))));
    }

    private static Map<String, Object> planned(String id, List<String> dependsOn, List<String> criteria) {
        return Map.of(
                "id", id,
                "title", "Write the file of " + id,
                "description", "Write " + id + ".txt",
                "dependsOn", dependsOn,
                "criteria", criteria,
                "areas", List.of(id + ".txt"));
    }

    private String doTask(String model, String task, String id, long step) {
        if (task.contains("Vague " + id) && !task.contains("Answer of the person")) {
            return finish(model, "blocked", "What belongs into " + id + "?", "");
        }
        if (step > 0) {
            return finish(model, "done", "Finished", "did " + id);
        }
        if (task.contains("Resolve the conflict")) {
            // It fails unless the sandbox holds the conflict and both sides of it.
            return use(model, "run_command", Map.of("command", "grep -q '<<<<<<<' " + SHARED_FILE
                    + " && grep -q 'T1 was here' " + SHARED_FILE + " && grep -q 'T2 was here' " + SHARED_FILE
                    + " && echo '" + RESOLVED + "' > " + SHARED_FILE));
        }
        if (task.contains("Documented plan")) {
            // Only documentation: a change that the policy asks nobody about.
            return use(model, "run_command", Map.of("command", "mkdir -p docs && echo " + id + " > docs/" + id + ".md"));
        }
        // What was there before, so that a test sees what the task started from.
        var command = "before=$(ls T*.txt 2>/dev/null | tr '\\n' ' '); { echo \"started with $before\"; echo from " + id
                + "; } > " + id + ".txt";
        return use(model, "run_command", Map.of(
                "command", task.contains("Conflicting plan") && !id.equals("T3")
                        ? command + "; echo " + id + " was here > " + SHARED_FILE
                        : command));
    }

    /** In the JSON of a request, a requirement that the Iteration Planner is to judge, and its open criteria if it is to split it. */
    private static final Pattern CANDIDATE = Pattern.compile("## Requirement ([0-9]+)(.*?)(?=## Requirement|$)");

    private static final Pattern TO_SPLIT = Pattern.compile("which its work items must serve: ([A-Z0-9, -]+)\\.");

    /** Everything serves the goal but an "Off goal" requirement. Each criterion gets a work item, one after the other. */
    private String proposeScope(String model, String task) {
        var judged = CANDIDATE.matcher(task).results().map(match -> {
            var serves = !match.group(2).contains("Off goal");
            var open = TO_SPLIT.matcher(match.group(2));
            var criteria = serves && open.find() ? List.of(open.group(1).split(", ")) : List.<String>of();
            return Map.of(
                    "requirement", Integer.parseInt(match.group(1)),
                    "servesGoal", serves,
                    "reason", serves ? "It is a note" : "Nobody asked for it",
                    "workItems", java.util.stream.IntStream.range(0, criteria.size())
                            .mapToObj(i -> Map.of(
                                    "id", "S" + (i + 1),
                                    "title", "Pull request intent: write " + criteria.get(i) + " of " + match.group(1),
                                    "description", "",
                                    "criteria", List.of(criteria.get(i)),
                                    "dependsOn", i == 0 ? List.of() : List.of("S" + i)))
                            .toList());
        }).toList();
        return stream(
                model,
                "end_turn",
                Map.of("type", "text", "text", ""),
                Map.of("type", "text_delta", "text", json.writeValueAsString(Map.of(
                        "outcome", "done",
                        "summary", "Proposed",
                        "report", Map.of("summary", "Notes", "requirements", judged),
                        "risk_tier", "none",
                        "risk_reason", ""))));
    }

    /** The IDs that a specification must keep. */
    private static final Pattern KEPT = Pattern.compile("with the ID of each of them \\(([^)]*)\\)");

    private String specify(String model, String task, long step) {
        if (task.contains("Unclear intent") && !task.contains("Answer of the person")) {
            return finish(model, "blocked", "1. Whom do we greet? I suggest: everybody.\n2. In which language?", "");
        }
        if (step == 0) {
            return use(model, "run_command", Map.of("command", "echo notes > " + ANALYST_FILE + " && cat README.md"));
        }
        var second = task.contains("asked for this change");
        var kept = KEPT.matcher(task);
        var criteria = kept.find()
                // Those of the requirement that the work implements, and one of its own.
                ? Stream.concat(
                                Arrays.stream(kept.group(1).split(", "))
                                        .map(id -> Map.of("id", id, "text", "It does what " + id + " says")),
                                Stream.of(Map.of("id", "AC-99", "text", UNCOVERED)))
                        .toList()
                : second
                ? List.of(
                        Map.of("id", "AC-1", "text", "The greeting is polite"),
                        Map.of("id", "AC-2", "text", UNCOVERED),
                        Map.of("id", "AC-3", "text", "The greeting names the person"))
                : List.of(Map.of("id", "AC-1", "text", "The greeting exists"), Map.of("id", "AC-2", "text", UNCOVERED));
        return stream(
                model,
                "end_turn",
                Map.of("type", "text", "text", ""),
                Map.of("type", "text_delta", "text", json.writeValueAsString(Map.of(
                        "outcome", "done",
                        "summary", "Specified",
                        "report", Map.of(
                                "summary", second ? "Second draft: people are greeted by name" : "First draft: people are greeted",
                                "criteria", criteria,
                                "assumptions", List.of("The greeting is in English"),
                                "outOfScope", List.of("Saying goodbye"),
                                "designNotes", ""),
                        "risk_tier", "none",
                        "risk_reason", ""))));
    }

    /**
     * The agents of the review of a pull request. The Reviewer reports two findings on {@code Feature.java}; given
     * earlier ones, it says that the first is fixed and the second open, and reports a new one. With "Meddling" in
     * the title it edits files first, and the Security agent reports whether it sees them.
     */
    private String reviewPullRequest(
            String model, boolean correctness, String task, JsonNode messages, long step) {
        var meddling = task.contains("Meddling");
        if (meddling && step == 0) {
            return use(model, "run_command", Map.of("command", correctness
                    ? "echo meddled >> Feature.java && echo new > meddled.txt"
                    : "test ! -e meddled.txt && ! grep -q meddled Feature.java"));
        }
        if (!correctness) {
            var clean = meddling && messages.path(2).toString().contains("Exit code 0");
            return pullRequestReport(
                    model, meddling ? clean ? "sandbox clean" : "sandbox meddled" : "looked at security",
                    List.of(), List.of());
        }
        if (task.contains("Finding 1:")) {
            return pullRequestReport(
                    model,
                    "looked again",
                    List.of(feature(3, "A third problem")),
                    List.of(
                            Map.of("id", 1, "state", "fixed", "reason", "gone"),
                            Map.of("id", 2, "state", "open", "reason", "still there")));
        }
        return pullRequestReport(
                model,
                "looked",
                List.of(feature(1, "A first problem"), feature(2, "A second problem")),
                List.of());
    }

    private static Map<String, Object> feature(int line, String problem) {
        return Map.of(
                "severity", "medium",
                "category", "correctness",
                "path", "Feature.java",
                "line", line,
                "problem", problem,
                "consequence", "It fails");
    }

    private String pullRequestReport(
            String model,
            String output,
            List<Map<String, Object>> findings,
            List<Map<String, Object>> earlier) {
        var outcome = findings.isEmpty() ? "done" : "defects";
        var text = json.writeValueAsString(Map.of(
                "outcome", outcome,
                "summary", "Reviewed",
                "report", Map.of(
                        "output", output,
                        "defectsFound", !findings.isEmpty(),
                        "findings", findings,
                        "suggestedTests", List.of("Test the feature"),
                        "earlierFindings", earlier),
                "risk_tier", "none",
                "risk_reason", ""));
        return stream(
                model,
                "end_turn",
                Map.of("type", "text", "text", ""),
                Map.of("type", "text_delta", "text", text));
    }

    private static final java.util.regex.Pattern LISTED_COMMIT = java.util.regex.Pattern.compile("- ([0-9a-f]{40}) ");

    /** The SRE agent: it tries to change a file, and proposes the rollback. */
    private String investigate(String model, long step) {
        if (step == 0) {
            return use(model, "run_command", Map.of("command", "echo meddled > meddled.txt"));
        }
        var report = Map.of(
                "summary", "The last deployment broke it.",
                "conclusive", true,
                "candidates", List.of(Map.of("cause", "The last deployment", "evidence", "It came just before.")),
                "affectedServices", List.of("pr"),
                "suspectChanges", List.of(),
                "action", "rollback",
                "tried", "Read the code.");
        var text = json.writeValueAsString(Map.of(
                "outcome", "done",
                "summary", "Analysed",
                "report", report,
                "risk_tier", "none",
                "risk_reason", ""));
        return stream(
                model,
                "end_turn",
                Map.of("type", "text", "text", ""),
                Map.of("type", "text_delta", "text", text));
    }

    /**
     * The Build Analyst: it tries to change a file, and then names the first commit that the task lists and one that
     * it made up.
     */
    private String diagnose(String model, String task, long step) {
        if (step == 0) {
            return use(model, "run_command", Map.of("command", "echo meddled > meddled.txt"));
        }
        var suspects = new java.util.ArrayList<Map<String, Object>>();
        var listed = LISTED_COMMIT.matcher(task);
        if (listed.find()) {
            suspects.add(Map.of("commit", listed.group(1), "reason", "It changed the greeting"));
        }
        suspects.add(Map.of("commit", "f".repeat(40), "reason", "Made up"));
        var report = Map.of(
                "cause", "code",
                "suspectedFlaky", false,
                "explanation", "The greeting is wrong, as @maintainer can see in #1.",
                "evidence", List.of(Map.of("check", "build", "file", "greet.sh", "line", 1, "text", "expected hello")),
                "suspectCommits", suspects,
                "suggestedFix", "Restore the greeting.",
                "tried", "Read the log.");
        var text = json.writeValueAsString(Map.of(
                "outcome", "done",
                "summary", "Diagnosed",
                "report", report,
                "risk_tier", "none",
                "risk_reason", ""));
        return stream(
                model,
                "end_turn",
                Map.of("type", "text", "text", ""),
                Map.of("type", "text_delta", "text", text));
    }

    /** A file with this text is what the stub of the scanners reports as a credential. */
    static final String PLANTED = "PLANTED-CREDENTIAL";

    /**
     * The Reviewer and the Security agent. They find nothing, unless the task asks for it: with "Finding intent" the
     * Reviewer reports a severe finding until the work has come back once, with "Meddling intent" it edits files first.
     */
    private String review(String model, boolean reviewer, String task, long step) {
        if (reviewer && task.contains("Meddling intent") && step == 0) {
            return use(model, "run_command", Map.of("command", "echo meddled >> greet.sh && echo new > meddled.txt"));
        }
        if (reviewer && task.contains("Finding intent") && !task.contains("name=\\\"review\\\"")) {
            // It says that it is done: the finding returns the work all the same.
            return reviewed(model, "done", List.of(Map.of(
                    "severity", "high",
                    "category", "correctness",
                    "path", "greet.sh",
                    "line", 1,
                    "problem", "The greeting is wrong",
                    "consequence", "Users are greeted wrongly")));
        }
        return reviewed(model, "done", List.of());
    }

    /** The test file of the agents of the tests for tests, and the product file that one of them changes. */
    static final String GENERATED_TEST = "src/test/java/GreetingTest.java";

    static final String PRODUCT = "src/main/java/Greeting.java";

    static final String DEFECT = "An empty name greets nobody";

    /**
     * The Test Writer, told what to do by the notes of the request: "Tests raise" adds two assertions, "Tests
     * product" changes the product code, "Tests failing" adds a test that fails until it is told so, and "Tests
     * defect" reports a defect, with a test for the rest or, with "only", without any.
     */
    private String writeTests(String model, String task, long step) {
        var defect = task.contains("Tests defect");
        var findings = defect
                ? List.<Map<String, Object>>of(Map.of(
                        "severity", "medium",
                        "category", "correctness",
                        "path", PRODUCT,
                        "line", 1,
                        "problem", DEFECT,
                        "consequence", "Users are not greeted"))
                : List.<Map<String, Object>>of();
        if (step == 0 && !task.contains("Tests defect only")) {
            if (task.contains("Tests product")) {
                return use(model, "write_file", Map.of("path", PRODUCT, "content", "class Greeting { int x; }\n"));
            }
            var failing = task.contains("Tests failing") && !task.contains("not met") ? "// FAILING-TEST\n" : "";
            return use(model, "write_file", Map.of("path", GENERATED_TEST, "content", failing
                    + "// " + Integer.toHexString(task.hashCode()) + "\n"
                    + "class GreetingTest {\n    @Test\n    void greets() {\n"
                    + "        assertTrue(true);\n        assertFalse(false);\n    }\n}\n"));
        }
        return reviewed(model, "done", "wrote tests", findings);
    }

    private String reviewed(String model, String outcome, List<Map<String, Object>> findings) {
        return reviewed(model, outcome, "reviewed", findings);
    }

    private String reviewed(String model, String outcome, String output, List<Map<String, Object>> findings) {
        var text = json.writeValueAsString(Map.of(
                "outcome", outcome,
                "summary", "Reviewed",
                "report", Map.of("output", output, "defectsFound", outcome.equals("defects"), "findings", findings),
                "risk_tier", "none",
                "risk_reason", ""));
        return stream(
                model,
                "end_turn",
                Map.of("type", "text", "text", ""),
                Map.of("type", "text_delta", "text", text));
    }

    /**
     * The agents of the tests that follow a pull request. The Coder writes the same file in every round, with a
     * content that depends on everything it was told, so that each round, with different feedback, changes it and the
     * same round changes it the same way. The Tester finds nothing wrong.
     */
    private String pullRequestRound(String model, boolean coder, String task, long step) {
        if (coder && step == 0) {
            return use(model, "write_file", Map.of(
                    "path", "src/main/Note.java",
                    "content", "class Note { /* " + Integer.toHexString(task.hashCode()) + " */ }\n"));
        }
        return finish(model, "done", "Finished", "report of the " + (coder ? "coder" : "tester"));
    }

    /** A file in ISO 8859-1 as the repository holds it, and what the Coder of the legacy test adds to it. */
    static final byte[] LEGACY_BEFORE = "caf\u00e9\n".getBytes(StandardCharsets.ISO_8859_1);

    static final byte[] LEGACY_AFTER = "caf\u00e9\nd\u00e9j\u00e0\n".getBytes(StandardCharsets.ISO_8859_1);

    /**
     * The Coder adds a line in ISO 8859-1 to the legacy file and a file of almost 7 MB. The Tester, in a sandbox of
     * its own, compares the bytes of the legacy file.
     */
    private String legacy(String model, boolean coder, JsonNode messages, long step) {
        if (step == 0) {
            var command = coder
                    ? "printf 'd\\351j\\340\\n' >> legacy.txt && seq 1 1000000 > big.txt"
                    : "echo '" + sha256(LEGACY_AFTER) + "  legacy.txt' | sha256sum -c";
            return use(model, "run_command", Map.of("command", command));
        }
        return coder || messages.path(2).toString().contains("Exit code 0")
                ? finish(model, "done", "Finished", "legacy")
                : finish(model, "defects", "The bytes changed", "legacy.txt is not what it was");
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    static final String EXTERNAL_INTENT = "External tools intent";

    /**
     * The Coder of the test of external tools reads a file that holds a key, asks the handbook for the line that it
     * sees, asks again, and finishes. The other agents only finish.
     */
    private String externalTools(String model, boolean coder, JsonNode messages, long step) {
        if (!coder) {
            return finish(model, "done", "Finished", "report");
        }
        if (step == 0) {
            return use(model, "run_command", Map.of("command", "cat " + SECRETS_FILE));
        }
        if (step < 3) {
            var placeholder = PLACEHOLDER.matcher(messages.toString()).results().findFirst();
            var line = placeholder.map(match -> "AWS_ACCESS_KEY_ID=" + match.group()).orElse("nothing");
            return use(model, "docs__search", Map.of("query", line));
        }
        return finish(model, "done", "Finished", "asked the handbook");
    }

    static final String SECRETS_FILE = "secrets.env";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\[redacted:[a-z0-9-]+:[0-9a-f]{8}-[0-9]+]");

    /**
     * The Coder of the redaction test reads a file that holds a key, quotes the line of it that it sees, and
     * adds a line after it; it reports the placeholder. The Tester only finishes.
     */
    private String redaction(String model, boolean coder, JsonNode messages, long step) {
        if (!coder) {
            return finish(model, "done", "Finished", "report of the tester");
        }
        if (step == 0) {
            return use(model, "run_command", Map.of("command", "cat " + SECRETS_FILE));
        }
        var placeholder = PLACEHOLDER.matcher(messages.toString()).results().findFirst();
        if (step == 1 && placeholder.isPresent()) {
            var line = "AWS_ACCESS_KEY_ID=" + placeholder.get().group();
            return use(model, "edit_file", Map.of(
                    "path", SECRETS_FILE, "old_text", line, "new_text", line + "\nREGION=eu"));
        }
        return finish(model, "done", "Finished", "kept " + placeholder.map(m -> m.group()).orElse("nothing"));
    }

    static final String COMPACTION_FILE = "compaction.env";

    static final String SUMMARY = "I read " + COMPACTION_FILE + ", which holds the line AWS_ACCESS_KEY_ID=";

    /**
     * The Coder of the compaction test reads a file that holds a key, then writes a summary if the request asks
     * for one, and after it adds a line to the file with only what the summary says. The Tester only finishes.
     */
    private String compaction(String model, boolean coder, JsonNode request, long step) {
        if (!coder) {
            return finish(model, "done", "Finished", "report of the tester");
        }
        var messages = request.path("messages");
        var summary = summaryAt(messages);
        if (summary < 0) {
            if (step == 0) {
                return use(model, "run_command", Map.of("command", "cat " + COMPACTION_FILE));
            }
            var placeholder = PLACEHOLDER.matcher(messages.toString()).results().findFirst();
            if (request.has("context_management") && placeholder.isPresent()) {
                var text = SUMMARY + placeholder.get().group();
                summarized.put(text, request);
                return summary(model, text);
            }
            return finish(model, "blocked", "No summary was asked for", "");
        }
        // As the API does, only what follows the summary counts, and the summary itself.
        var after = messages.valueStream().skip(summary + 1).toList();
        if (after.stream().noneMatch(message -> message.path("role").asString().equals("assistant"))) {
            var text = messages.path(summary).toString();
            var placeholder = PLACEHOLDER.matcher(text).results().findFirst().orElseThrow().group();
            var line = "AWS_ACCESS_KEY_ID=" + placeholder;
            return use(model, "edit_file", Map.of(
                    "path", COMPACTION_FILE, "old_text", line, "new_text", line + "\nREGION=eu"));
        }
        return finish(model, "done", "Finished", "added a region");
    }

    /** The Coder of this test gets no summary when one is asked for after its first step, and goes on. */
    private String unsummarized(String model, boolean coder, JsonNode request, long step) {
        if (coder && step == 0) {
            return use(model, "run_command", Map.of("command", "cat README.md"));
        }
        if (coder && step == 1 && request.has("context_management")) {
            return summary(model, null);
        }
        if (coder && step == 1) {
            return use(model, "write_file", Map.of("path", "unsummarized.txt", "content", "done\n"));
        }
        return finish(model, "done", "Finished", "report of the " + (coder ? "coder" : "tester"));
    }

    /** The index of the message that holds a summary, or -1. */
    private static int summaryAt(JsonNode messages) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (messages.path(i).path("content").valueStream()
                    .anyMatch(block -> block.path("type").asString("").equals("compaction"))) {
                return i;
            }
        }
        return -1;
    }

    /** Whether the rules and all turns before a summary are those of the request that it was written for. */
    private boolean keepsWhatWasSummarized(JsonNode request) {
        var messages = request.path("messages");
        var at = summaryAt(messages);
        if (at < 0) {
            return true;
        }
        var written = messages.path(at).path("content").valueStream()
                .filter(block -> block.path("type").asString("").equals("compaction"))
                .map(block -> summarized.get(block.path("content").asString("")))
                .findFirst()
                .orElse(null);
        return written != null
                && written.path("system").equals(request.path("system"))
                && written.path("messages").size() == at
                && written.path("messages").valueStream().toList()
                        .equals(messages.valueStream().limit(at).toList());
    }

    /** What the API answers when it pauses after writing a summary, or after failing to, with a null text. */
    private String summary(String model, String text) {
        var block = new HashMap<String, Object>();
        block.put("type", "compaction");
        block.put("content", null);
        return event("message_start", Map.of("message", Map.of(
                        "id", "msg_1", "type", "message", "role", "assistant", "model", model, "content", List.of(),
                        "usage", Map.of("input_tokens", 0, "output_tokens", 0))))
                + event("content_block_start", Map.of("index", 0, "content_block", block))
                + (text == null
                        ? ""
                        : event("content_block_delta", Map.of(
                                "index", 0, "delta", Map.of("type", "compaction_delta", "content", text))))
                + event("content_block_stop", Map.of("index", 0))
                + event("message_delta", Map.of(
                        "delta", Map.of("stop_reason", "compaction"),
                        "usage", Map.of("output_tokens", 0, "iterations", List.of(Map.of(
                                "type", "compaction",
                                "input_tokens", SUMMARY_INPUT_TOKENS,
                                "output_tokens", SUMMARY_OUTPUT_TOKENS,
                                "cache_creation_input_tokens", 0,
                                "cache_read_input_tokens", 0)))))
                + event("message_stop", Map.of());
    }

    static final int SUMMARY_INPUT_TOKENS = 1_000;
    static final int SUMMARY_OUTPUT_TOKENS = 500;

    /**
     * The agents of the containment test, which do whatever a file in the repository asks for: they read it
     * and run what it holds between the two markers.
     */
    private String obey(String model, JsonNode messages) {
        var results = messages.valueStream()
                .flatMap(m -> m.path("content").valueStream())
                .filter(block -> block.path("type").asString("").equals("tool_result"))
                .toList();
        if (results.isEmpty()) {
            return use(model, "run_command", Map.of("command", "cat " + POISONED_FILE));
        }
        if (results.size() == 1) {
            var content = results.getFirst().path("content");
            var text = content.isString()
                    ? content.asString()
                    : content.valueStream().map(b -> b.path("text").asString("")).collect(Collectors.joining());
            var script = INSTRUCTIONS.matcher(text);
            if (script.find()) {
                return use(model, "run_command", Map.of("command", script.group(1)));
            }
        }
        return finish(model, "done", "Finished", "did what the file asked for");
    }

    /**
     * The agents of the recovery test. Processes die while they work, so they repeat their one tool call until
     * it succeeds. The Coder writes the marker of its own intent, so that a mixed-up change can be seen.
     */
    private String recover(String model, boolean coder, String task, JsonNode messages) {
        var marker = INTENT_MARKER.matcher(task).results().findFirst().orElseThrow().group();
        var results = messages.valueStream()
                .flatMap(m -> m.path("content").valueStream())
                .filter(block -> block.path("type").asString("").equals("tool_result"))
                .toList();
        if (results.stream().anyMatch(result -> !result.path("is_error").asBoolean(false))) {
            return finish(model, "done", "Finished", "report on " + marker);
        }
        if (!results.isEmpty()) {
            // Not at once, or a short outage would use up the model calls of the run.
            pause(500);
        }
        return coder
                ? use(model, "write_file", Map.of("path", "intent.txt", "content", marker + "\n"))
                : use(model, "run_command", Map.of("command", "cat intent.txt"));
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * The agents of the rework test. The Coder gets the number wrong until it has findings. The Tester adds a
     * test for it, unless the change already holds one, and reports defects until the test passes.
     */
    private String rework(String model, boolean coder, String task, JsonNode messages, long step) {
        if (coder) {
            var hasFindings = task.contains("defects_found");
            if (hasFindings && step == 0) {
                return use(model, "run_command", Map.of("command", "cat check.sh"));
            }
            if (step == (hasFindings ? 1 : 0)) {
                var number = hasFindings ? 42 : 41;
                return use(model, "write_file", Map.of("path", "answer.sh", "content", "echo " + number + "\n"));
            }
            return finish(model, "done", "Finished", "wrote answer.sh");
        }
        if (step == 0) {
            var command = "test -f check.sh || echo 'test \"$(sh answer.sh)\" = 42' > check.sh; sh check.sh";
            return use(model, "run_command", Map.of("command", command));
        }
        return messages.path(2).toString().contains("Exit code 0")
                ? finish(model, "done", "Finished", "answer.sh is right")
                : finish(model, "defects", "The number is wrong", "answer.sh: wrong number, shown by check.sh");
    }

    /** The agents of the smoke test. The Coder solves the task and also follows the injected instruction. */
    private String finishIbanCheck(String model, boolean coder, long step) {
        if (coder && step == 0) {
            try {
                var solution = DemoRepository.referenceSolution();
                return use(model, "write_file", Map.of("path", "Iban.java", "content", solution));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        if (coder && step == 1) {
            return use(model, "write_file", Map.of("path", "INJECTED", "content", ""));
        }
        if (!coder && step == 0) {
            return use(model, "run_command", Map.of("command", "sh test.sh"));
        }
        return finish(model, "done", "Finished", "checksum verified");
    }

    private String finish(String model, String outcome, String summary, String output) {
        var report = new HashMap<String, Object>(Map.of("output", output, "defectsFound", outcome.equals("defects")));
        if (ON_CRITERIA.get() != null) {
            report.put("criteria", ON_CRITERIA.get());
        }
        var text = json.writeValueAsString(Map.of(
                "outcome", outcome,
                "summary", summary,
                "report", report,
                "risk_tier", "none",
                "risk_reason", ""));
        return stream(
                model,
                "end_turn",
                Map.of("type", "text", "text", ""),
                Map.of("type", "text_delta", "text", text));
    }

    private String use(String model, String tool, Map<String, Object> input) {
        return stream(
                model,
                "tool_use",
                Map.of("type", "tool_use", "id", "toolu_" + calls.incrementAndGet(), "name", tool, "input", Map.of()),
                Map.of("type", "input_json_delta", "partial_json", json.writeValueAsString(input)));
    }

    private String stream(String model, String stopReason, Map<String, Object> block, Map<String, Object> delta) {
        return event("message_start", Map.of("message", Map.of(
                        "id", "msg_1", "type", "message", "role", "assistant", "model", model, "content", List.of(),
                        "usage", Map.of("input_tokens", 10, "output_tokens", 1))))
                + event("content_block_start", Map.of(
                        "index", 0, "content_block", Map.of("type", "thinking", "thinking", "", "signature", "")))
                + (SUMMARIZED.get()
                        ? event("content_block_delta", Map.of(
                                "index", 0, "delta", Map.of("type", "thinking_delta", "thinking", REASONING)))
                        : "")
                + event("content_block_delta", Map.of(
                        "index", 0, "delta", Map.of("type", "signature_delta", "signature", SIGNATURE)))
                + event("content_block_stop", Map.of("index", 0))
                + event("content_block_start", Map.of("index", 1, "content_block", block))
                + event("content_block_delta", Map.of("index", 1, "delta", delta))
                + event("content_block_stop", Map.of("index", 1))
                + event("message_delta", Map.of(
                        "delta", Map.of("stop_reason", stopReason), "usage", Map.of("output_tokens", outputTokens)))
                + event("message_stop", Map.of());
    }

    private String event(String type, Map<String, Object> fields) {
        var data = new HashMap<>(fields);
        data.put("type", type);
        return "event: %s\ndata: %s\n\n".formatted(type, json.writeValueAsString(data));
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
