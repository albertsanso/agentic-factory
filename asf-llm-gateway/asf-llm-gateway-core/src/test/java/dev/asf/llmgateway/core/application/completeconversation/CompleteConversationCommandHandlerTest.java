package dev.asf.llmgateway.core.application.completeconversation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.asf.agentexecution.api.ModelCallUsage;
import dev.asf.governance.api.BudgetCheck;
import dev.asf.llmgateway.core.BudgetUsedUp;
import dev.asf.llmgateway.core.ModelFailure;
import dev.asf.llmgateway.core.RunAllowance;
import dev.asf.llmgateway.core.UsageRecorder;
import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import dev.asf.llmgateway.core.domain.model.ModelRequest;
import dev.asf.llmgateway.core.domain.model.ModelRoute;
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
            var handler = new CompleteConversationCommandHandler(provider, 10, usage, allowance);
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
            new CompleteConversationCommandHandler(provider, 10, usage, allowance)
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
