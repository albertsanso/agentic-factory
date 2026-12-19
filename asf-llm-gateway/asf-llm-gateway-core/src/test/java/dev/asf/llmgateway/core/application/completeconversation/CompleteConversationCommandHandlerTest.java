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
            var handler = new CompleteConversationCommandHandler(provider, 10, usage, allowance, new Redactor(Set.of()));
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
            holder.response = new CompleteConversationCommandHandler(provider, 10, usage, allowance, redactor)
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
            new CompleteConversationCommandHandler(provider, 10, usage, allowance, new Redactor(Set.of()))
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
