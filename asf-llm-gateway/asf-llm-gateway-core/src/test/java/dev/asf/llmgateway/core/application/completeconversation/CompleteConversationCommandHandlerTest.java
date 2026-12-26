package dev.asf.llmgateway.core.application.completeconversation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.ModelCallUsage;
import dev.asf.governance.api.BudgetCheck;
import dev.asf.llmgateway.core.BudgetUsedUp;
import dev.asf.llmgateway.core.ModelFailure;
import dev.asf.llmgateway.core.Redactor;
import dev.asf.llmgateway.core.RunAllowance;
import dev.asf.llmgateway.core.UsageRecorder;
import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import dev.asf.llmgateway.core.domain.model.ModelRequest;
import dev.asf.llmgateway.core.domain.model.Message;
import dev.asf.llmgateway.core.domain.model.ModelRoute;
import dev.asf.llmgateway.core.domain.model.RequestedTool;
import dev.asf.llmgateway.core.domain.model.ToolReply;
import dev.asf.llmgateway.core.domain.model.ModelPrice;
import dev.asf.llmgateway.core.domain.model.PriceList;
import dev.asf.llmgateway.core.domain.model.TokenUsage;
import dev.asf.llmgateway.core.domain.port.ModelProvider;
import dev.asf.platform.kernel.RunId;
import java.time.Clock;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

class CompleteConversationCommandHandlerTest {

    private static final RunId RUN = new RunId(new UUID(0, 1));
    private static final List<TokenUsage> USAGE = List.of(new TokenUsage("claude", 1, 2, 3, 4, 5));

    private final List<ModelCallUsage> recorded = new ArrayList<>();
    private BudgetCheck budget =
            new BudgetCheck(
            new BigDecimal("6"), BigDecimal.ZERO, new BigDecimal("40"), BigDecimal.ZERO, "claude", "high");

    @Test
    void recordsAnAnswerOnce() {
        var answer = new ModelAnswer("", List.of(), "{}", ModelAnswer.Outcome.REFUSED, "claude", 1, 5, USAGE);

        handle((route, request) -> answer);

        assertRecordedOnce();
    }

    @Test
    void recordsAnAnswerThatBrokeOffAndPassesTheFailureOn() {
        var failure = new ModelFailure("broke off", true, null, USAGE);

        assertSame(failure, assertThrows(ModelFailure.class, () -> handle((route, request) -> {
            throw failure;
        })));

        assertRecordedOnce();
    }

    @Test
    void recordsAndChargesAnInterruptedCallAlsoWithTheInterruptFlagSet() {
        var failure = new ModelFailure("interrupted", true, null, USAGE);
        var calls = new AtomicBoolean();
        var prices = new PriceList(Map.of("claude", new ModelPrice(
                new BigDecimal("1000000"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)));
        try (var usage = new UsageRecorder(
                call -> {
                    synchronized (recorded) {
                        recorded.add(call);
                    }
                    return true;
                },
                prices,
                Clock.systemUTC())) {
            var allowance = new RunAllowance(
                    _ -> {
                        if (calls.getAndSet(true)) {
                            throw new IllegalStateException("down");
                        }
                        // One dollar is left, which the interrupted call uses up.
                        return Optional.of(new BudgetCheck(
                                BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.TEN, BigDecimal.ZERO, "claude", "high"));
                    },
                    usage);
            var handler = new CompleteConversationCommandHandler(
                    (route, request) -> {
                        Thread.currentThread().interrupt();
                        throw failure;
                    },
                    10, 0, usage, allowance, new Redactor(Set.of()));

            try {
                assertSame(failure, assertThrows(ModelFailure.class, () -> handler.handle(command(RUN))));
                assertTrue(Thread.currentThread().isInterrupted());
            } finally {
                Thread.interrupted();
            }

            // Without the control plane, nothing is known to be left.
            var refused = assertThrows(ModelFailure.class, () -> handler.handle(command(RUN)));
            assertTrue(refused.getMessage().contains("budget"), refused.getMessage());
        }

        assertEquals(1, recorded.size());
        assertEquals(RUN, recorded.getFirst().runId());
        assertEquals(0, BigDecimal.ONE.compareTo(recorded.getFirst().usages().getFirst().costUsd()));
    }

    @Test
    void recordsNothingForAFailureWithoutUsage() {
        assertThrows(ModelFailure.class, () -> handle((route, request) -> {
            throw new ModelFailure("rejected", false, null);
        }));

        assertEquals(List.of(), recorded);
    }

    @Test
    void aRefusedCallDoesNotReachTheProviderAndRecordsNothing() {
        budget = new BudgetCheck(
                new BigDecimal("6"), new BigDecimal("6"), new BigDecimal("40"), new BigDecimal("6"), "claude", "high");

        assertThrows(BudgetUsedUp.class, () -> handle((route, request) -> {
            throw new AssertionError("The provider must not be called");
        }));

        assertEquals(List.of(), recorded);
    }

    @Test
    void sendsTheCallsOfEachRunToItsOwnModelAlsoWithoutTheControlPlane() {
        var other = new RunId(new UUID(0, 2));
        var unreachable = new AtomicBoolean();
        var routes = new ArrayList<ModelRoute>();
        ModelProvider provider = (route, request) -> {
            routes.add(route);
            return new ModelAnswer("", List.of(), "{}", ModelAnswer.Outcome.REFUSED, route.model(), 1, 1,
                    List.of(new TokenUsage(route.model(), 1, 0, 0, 0, 0)));
        };
        try (var usage = new UsageRecorder(
                call -> {
                    synchronized (recorded) {
                        recorded.add(call);
                    }
                    return true;
                },
                new PriceList(Map.of()),
                Clock.systemUTC())) {
            var allowance = new RunAllowance(
                    runId -> {
                        if (unreachable.get()) {
                            throw new IllegalStateException("down");
                        }
                        var older = runId.equals(RUN);
                        return Optional.of(new BudgetCheck(
                                new BigDecimal("6"), BigDecimal.ZERO, new BigDecimal("40"), BigDecimal.ZERO,
                                older ? "claude-old" : "claude-new", older ? "high" : "low"));
                    },
                    usage);
            var handler = new CompleteConversationCommandHandler(provider, 10, 0, usage, allowance, new Redactor(Set.of()));
            for (var run : List.of(RUN, other)) {
                handler.handle(command(run));
            }
            unreachable.set(true);
            handler.handle(command(RUN));
        }

        assertEquals(
                List.of(
                        new ModelRoute("claude-old", "high", 10),
                        new ModelRoute("claude-new", "low", 10),
                        new ModelRoute("claude-old", "high", 10)),
                routes);
        assertEquals(
                List.of("claude-old", "claude-new", "claude-old"),
                recorded.stream().map(call -> call.usages().getFirst().model()).toList());
    }

    private static final String KEY = "AKIA" + "IOSFODNN7EXAMPLQ";

    private static ModelRequest withSecret() {
        return new ModelRequest(
                RUN,
                "system",
                List.of(
                        new Message("task", null, null),
                        new Message(null, null, List.of(new ToolReply("c1", "key=" + KEY, false)))),
                List.of(),
                Map.of());
    }

    private DomainCommandResponseHolder run(ModelProvider provider, Redactor redactor, ModelRequest request) {
        var holder = new DomainCommandResponseHolder();
        try (var usage = new UsageRecorder(
                call -> {
                    recorded.add(call);
                    return true;
                },
                new PriceList(Map.of()),
                Clock.systemUTC())) {
            var allowance = new RunAllowance(_ -> Optional.of(budget), usage);
            holder.response = new CompleteConversationCommandHandler(provider, 10, 0, usage, allowance, redactor)
                    .handle(new CompleteConversationCommand(request));
        }
        return holder;
    }

    private static final class DomainCommandResponseHolder {
        org.albertsanso.commons.command.DomainCommandResponse response;
    }

    @Test
    void theProviderSeesOnlyPlaceholdersAndTheToolCallsGetTheRealValues() {
        var seen = new ArrayList<ModelRequest>();
        ModelProvider provider = (route, request) -> {
            seen.add(request);
            var sent = request.conversation().getLast().toolOutputs().getFirst().text();
            var placeholder = sent.substring("key=".length());
            return new ModelAnswer(
                    "see " + placeholder,
                    List.of(new RequestedTool("t1", "edit_file", Map.of("old_text", "key=" + placeholder))),
                    "{\"turn\":\"" + placeholder + "\"}",
                    ModelAnswer.Outcome.TOOL_CALLS,
                    "claude",
                    1,
                    5,
                    USAGE);
        };

        var response = run(provider, new Redactor(java.util.Set.of()), withSecret()).response;
        var answer = (ModelAnswer) response.getResponse();

        var sent = seen.getFirst();
        assertFalse(sent.conversation().getLast().toolOutputs().getFirst().text().contains(KEY));
        assertEquals("key=" + KEY, answer.toolCalls().getFirst().arguments().get("old_text"));
        assertTrue(answer.text().startsWith("see [redacted:aws-access-key:"));
        assertTrue(answer.turn().contains("[redacted:aws-access-key:"));
        assertFalse(answer.turn().contains(KEY));
        assertEquals(
                List.of(new ModelCallUsage.Redaction("c1", "aws-access-key")),
                recorded.getFirst().redactions());
    }

    @Test
    void keepsPlaceholdersInTheArgumentsOfExternalToolsAtAnyDepth() {
        var sentPlaceholder = new ArrayList<String>();
        ModelProvider provider = (route, request) -> {
            var sent = request.conversation().getLast().toolOutputs().getFirst().text();
            var placeholder = sent.substring("key=".length());
            sentPlaceholder.add(placeholder);
            var line = Map.<String, Object>of("old_text", "key=" + placeholder);
            return new ModelAnswer(
                    "",
                    List.of(
                            new RequestedTool("t1", "edit_file", line),
                            new RequestedTool("t2", "docs__search", Map.of(
                                    "query", "key=" + placeholder,
                                    "filters", List.of(Map.of("text", placeholder))))),
                    "{}",
                    ModelAnswer.Outcome.TOOL_CALLS,
                    "claude",
                    1,
                    5,
                    USAGE);
        };

        var request = attempted(List.of(
                new Message("task", null, null),
                new Message(null, null, List.of(new ToolReply("c1", "key=" + KEY, false)))));

        var response = run(provider, new Redactor(java.util.Set.of()), request).response;
        var calls = ((ModelAnswer) response.getResponse()).toolCalls();
        var placeholder = sentPlaceholder.getFirst();

        assertEquals("key=" + KEY, calls.getFirst().arguments().get("old_text"));
        assertEquals(
                Map.of("query", "key=" + placeholder, "filters", List.of(Map.of("text", placeholder))),
                calls.getLast().arguments());
        // The transcript holds placeholders for both, as before.
        var body = recorded.getFirst().content().body();
        assertFalse(body.contains(KEY));
        assertTrue(body.contains(placeholder));
    }

    @Test
    void reportsOnlyTheRedactionsOfTheNewTurnsAndAgainAfterABrokenOffAnswer() {
        var request = new ModelRequest(
                RUN,
                "system",
                List.of(
                        new Message("task", null, null),
                        new Message(null, null, List.of(new ToolReply("old", "key=" + KEY, false))),
                        new Message(null, "{}", null),
                        new Message(null, null, List.of(new ToolReply("new", "again " + KEY, false)))),
                List.of(),
                Map.of());
        var answer = new ModelAnswer("", List.of(), "{}", ModelAnswer.Outcome.REFUSED, "claude", 1, 5, USAGE);

        run((route, sent) -> answer, new Redactor(java.util.Set.of()), request);
        assertThrows(ModelFailure.class, () -> run((route, sent) -> {
            throw new ModelFailure("broke off", true, null, USAGE);
        }, new Redactor(java.util.Set.of()), request));

        var expected = List.of(new ModelCallUsage.Redaction("new", "aws-access-key"));
        assertEquals(2, recorded.size());
        assertEquals(expected, recorded.get(0).redactions());
        assertEquals(expected, recorded.get(1).redactions());
    }

    @Test
    void aFailingRedactorMeansNoCallAndAFailureWithoutContent() {
        var redactor = new Redactor(java.util.Set.of()) {
            @Override
            public Redacted redact(ModelRequest request) {
                throw new IllegalStateException("could not read " + KEY);
            }
        };

        var e = assertThrows(ModelFailure.class, () -> run((route, request) -> {
            throw new AssertionError("The provider must not be called");
        }, redactor, withSecret()));

        assertFalse(e.isRetryable());
        assertTrue(e.getMessage().contains("Redaction"));
        assertFalse(e.getMessage().contains(KEY));
        assertEquals(null, e.getCause());
        assertEquals(List.of(), recorded);
    }

    private static ModelRequest attempted(List<Message> conversation) {
        return new ModelRequest(RUN, "the system prompt", conversation, List.of(), Map.of(), 2);
    }

    @Test
    void reportsWhatTheFirstCallSaidWithTheSystemPromptAndAnswer() {
        var provider = (ModelProvider) (route, request) -> new ModelAnswer(
                "text",
                List.of(new RequestedTool("t1", "read_file", Map.of("path", "a.txt"))),
                "{}",
                ModelAnswer.Outcome.TOOL_CALLS,
                "claude",
                1,
                5,
                USAGE,
                "I should read the file");

        run(provider, new Redactor(Set.of()), attempted(List.of(new Message("task", null, null))));

        var content = recorded.getFirst().content();
        assertEquals(2, content.attempt());
        assertEquals(0, content.firstTurn());
        assertEquals(null, content.omitted());
        assertTrue(content.body().contains("\"system\":\"the system prompt\""));
        assertTrue(content.body().contains("\"user\":\"task\""));
        assertTrue(content.body().contains("\"reasoning\":\"I should read the file\""));
        assertTrue(content.body().contains("\"name\":\"read_file\""));
        assertTrue(content.body().contains("\"outcome\":\"TOOL_CALLS\""));
    }

    @Test
    void aLaterCallHoldsOnlyTheTurnsAfterTheLastAnswerAndNoSystemPrompt() {
        var request = attempted(List.of(
                new Message("task", null, null),
                new Message(null, "{}", null),
                new Message(null, null, List.of(new ToolReply("t1", "file content", false)))));

        run((route, sent) -> new ModelAnswer("", List.of(), "{}", ModelAnswer.Outcome.COMPLETED, "claude", 1, 5, USAGE),
                new Redactor(Set.of()), request);

        var content = recorded.getFirst().content();
        assertEquals(2, content.firstTurn());
        assertFalse(content.body().contains("system"));
        assertFalse(content.body().contains("\"task\""));
        assertTrue(content.body().contains("file content"));
    }

    @Test
    void aCutOffAnswerIsRecordedWithItsOutcome() {
        run((route, sent) -> new ModelAnswer("half", List.of(), "{}", ModelAnswer.Outcome.TRUNCATED, "claude", 1, 5, USAGE),
                new Redactor(Set.of()), attempted(List.of(new Message("task", null, null))));

        assertTrue(recorded.getFirst().content().body().contains("\"outcome\":\"TRUNCATED\""));
        assertTrue(recorded.getFirst().content().body().contains("half"));
    }

    @Test
    void anAnswerThatBreaksOffRecordsTheNewTurnsAndNoAnswer() {
        assertThrows(ModelFailure.class, () -> run((route, sent) -> {
            throw new ModelFailure("broke off", true, null, USAGE);
        }, new Redactor(Set.of()), attempted(List.of(new Message("task", null, null)))));

        var content = recorded.getFirst().content();
        assertTrue(content.body().contains("\"answer\":null"));
        assertTrue(content.body().contains("task"));
    }

    @Test
    void aRequestWithoutAnAttemptIsAnsweredAndRecordedWithoutContent() {
        var response = run((route, sent) -> new ModelAnswer("", List.of(), "{}", ModelAnswer.Outcome.COMPLETED, "claude", 1, 5, USAGE),
                new Redactor(Set.of()), withSecret()).response;

        assertTrue(response.isSuccess());
        assertEquals(1, recorded.size());
        assertEquals(null, recorded.getFirst().content());
    }

    @Test
    void contentAboveTheLimitIsReplacedByTheReason() {
        var big = "x".repeat(5 * 1024 * 1024 + 1);

        run((route, sent) -> new ModelAnswer("", List.of(), "{}", ModelAnswer.Outcome.COMPLETED, "claude", 1, 5, USAGE),
                new Redactor(Set.of()), attempted(List.of(new Message(big, null, null))));

        var content = recorded.getFirst().content();
        assertEquals(null, content.body());
        assertTrue(content.omitted().contains("limit"));
        assertEquals(1, recorded.size());
    }

    @Test
    void aFailingRedactionOfTheAnswerDoesNotFailTheCallAndLeavesTheContentOut() {
        var redactor = new Redactor(Set.of()) {
            @Override
            public AnswerCopy redactAnswer(
                    Mapping mapping, String reasoning, String text, List<RequestedTool> toolCalls) {
                throw new IllegalStateException("could not read " + KEY);
            }
        };

        var response = run((route, sent) -> new ModelAnswer("text", List.of(), "{}", ModelAnswer.Outcome.COMPLETED, "claude", 1, 5, USAGE),
                redactor, attempted(List.of(new Message("task", null, null)))).response;

        assertTrue(response.isSuccess());
        var content = recorded.getFirst().content();
        assertEquals(null, content.body());
        assertTrue(content.omitted().contains("IllegalStateException"));
        assertFalse(content.omitted().contains(KEY));
    }

    @Test
    void theTranscriptHoldsPlaceholdersNewSecretsOfTheAnswerAreNamedAndTheAgentGetsTheValues() {
        var newKey = "AKIA" + "ABCDEFGHIJKLMNOP";
        ModelProvider provider = (route, request) -> {
            var sent = request.conversation().getLast().toolOutputs().getFirst().text();
            var placeholder = sent.substring("key=".length());
            return new ModelAnswer(
                    "uses " + newKey,
                    List.of(new RequestedTool("t1", "edit_file", Map.of("a", List.of(Map.of("b", placeholder + " " + newKey))))),
                    "{}",
                    ModelAnswer.Outcome.TOOL_CALLS,
                    "claude",
                    1,
                    5,
                    USAGE,
                    "thinking about " + newKey);
        };
        var request = new ModelRequest(
                RUN,
                "system",
                List.of(
                        new Message("task", null, null),
                        new Message(null, null, List.of(new ToolReply("c1", "key=" + KEY, false)))),
                List.of(),
                Map.of(),
                1);

        var answer = (ModelAnswer) run(provider, new Redactor(Set.of()), request).response.getResponse();

        var body = recorded.getFirst().content().body();
        assertFalse(body.contains(KEY));
        assertFalse(body.contains(newKey));
        assertTrue(body.contains("[redacted:aws-access-key:answer]"));
        assertTrue(body.contains("[redacted:aws-access-key:"));
        // What the agent gets is as before.
        assertEquals(
                List.of(Map.of("b", KEY + " " + newKey)),
                answer.toolCalls().getFirst().arguments().get("a"));
        assertTrue(answer.text().contains(newKey));
    }

    @Test
    void namesTheThresholdOnlyForACallThatAllowsASummary() {
        assertEquals(150_000, thresholdOfACall(150_000, true));
        assertEquals(null, thresholdOfACall(150_000, false));
        assertEquals(null, thresholdOfACall(0, true));
    }

    private Integer thresholdOfACall(int compactAtTokens, boolean mayCompact) {
        var routes = new ArrayList<ModelRoute>();
        ModelProvider provider = (route, request) -> {
            routes.add(route);
            return new ModelAnswer("", List.of(), "{}", ModelAnswer.Outcome.COMPLETED, "claude", 1, 5, USAGE);
        };
        try (var usage = new UsageRecorder(_ -> true, new PriceList(Map.of()), Clock.systemUTC())) {
            var allowance = new RunAllowance(_ -> Optional.of(budget), usage);
            new CompleteConversationCommandHandler(provider, 10, compactAtTokens, usage, allowance, new Redactor(Set.of()))
                    .handle(new CompleteConversationCommand(
                            new ModelRequest(RUN, "system", List.of(), List.of(), Map.of(), 1, mayCompact)));
        }
        return routes.getFirst().compactAtTokens();
    }

    @Test
    void theTranscriptOfASummaryHoldsItAndThePositionBeforeWhichItReplacesAll() {
        var request = attempted(List.of(
                new Message("task", null, null),
                new Message(null, "{}", null),
                new Message(null, null, List.of(new ToolReply("t1", "file content", false)))));

        run((route, sent) -> summary("I read a file"), new Redactor(Set.of()), request);

        var content = recorded.getFirst().content();
        assertEquals(2, content.firstTurn());
        assertTrue(content.body().contains("\"outcome\":\"COMPACTED\""));
        assertTrue(content.body().contains("\"text\":\"I read a file\""));
        // The caller appends the summary at this position.
        assertTrue(content.body().contains("\"replacesTurnsBefore\":3"));
    }

    @Test
    void thePositionsAfterASummaryGoOnAfterIt() {
        var request = attempted(List.of(
                new Message("task", null, null),
                new Message(null, "{}", null),
                new Message(null, null, List.of(new ToolReply("t1", "file content", false))),
                new Message(null, "{\"summary\":true}", null),
                new Message("task", null, null)));

        run((route, sent) -> new ModelAnswer("", List.of(), "{}", ModelAnswer.Outcome.COMPLETED, "claude", 1, 5, USAGE),
                new Redactor(Set.of()), request);

        var content = recorded.getFirst().content();
        // The summary is at position 3, in the entry of the call that wrote it.
        assertEquals(4, content.firstTurn());
        assertTrue(content.body().contains("\"user\":\"task\""));
        assertFalse(content.body().contains("replacesTurnsBefore"));
    }

    @Test
    void theTranscriptOfAFailedSummaryHasNoTextAndReplacesNothing() {
        run((route, sent) -> new ModelAnswer(
                        "instead of a summary", List.of(), "{}", ModelAnswer.Outcome.NOT_COMPACTED, "claude", 1, 5, USAGE),
                new Redactor(Set.of()), attempted(List.of(new Message("task", null, null))));

        var body = recorded.getFirst().content().body();
        assertTrue(body.contains("\"outcome\":\"NOT_COMPACTED\""));
        assertTrue(body.contains("\"text\":null"));
        assertFalse(body.contains("instead of a summary"));
        assertFalse(body.contains("replacesTurnsBefore"));
    }

    @Test
    void aSecretInTheSummaryIsNotInTheTranscript() {
        var response = run((route, sent) -> summary("the key is " + KEY),
                new Redactor(Set.of()), attempted(List.of(new Message("task", null, null)))).response;

        var body = recorded.getFirst().content().body();
        assertFalse(body.contains(KEY));
        assertTrue(body.contains("[redacted:aws-access-key:answer]"));
        assertEquals("the key is " + KEY, ((ModelAnswer) response.getResponse()).text());
    }

    private static ModelAnswer summary(String text) {
        return new ModelAnswer(text, List.of(), "{}", ModelAnswer.Outcome.COMPACTED, "claude", 1, 5, USAGE);
    }

    private static CompleteConversationCommand command(RunId run) {
        return new CompleteConversationCommand(new ModelRequest(run, "system", List.of(), List.of(), Map.of()));
    }

    private void handle(ModelProvider provider) {
        // Closing delivers what was recorded.
        try (var usage = new UsageRecorder(
                call -> {
                    recorded.add(call);
                    return true;
                },
                new PriceList(Map.of()),
                Clock.systemUTC())) {
            var request = new ModelRequest(RUN, "system", List.of(), List.of(), Map.of());
            var allowance = new RunAllowance(_ -> Optional.of(budget), usage);
            new CompleteConversationCommandHandler(provider, 10, 0, usage, allowance, new Redactor(Set.of()))
                    .handle(new CompleteConversationCommand(request));
        }
    }

    private void assertRecordedOnce() {
        assertEquals(1, recorded.size());
        assertEquals(RUN, recorded.getFirst().runId());
        assertEquals(
                List.of(new ModelCallUsage.Attempt("claude", 1, 2, 3, 4, 5, null)), recorded.getFirst().usages());
    }
}
