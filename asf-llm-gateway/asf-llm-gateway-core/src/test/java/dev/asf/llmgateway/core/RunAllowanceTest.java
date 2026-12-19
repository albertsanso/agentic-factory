package dev.asf.llmgateway.core;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.governance.api.BudgetCheck;
import dev.asf.governance.api.BudgetGuard;
import dev.asf.llmgateway.core.domain.model.ModelPrice;
import dev.asf.llmgateway.core.domain.model.PriceList;
import dev.asf.llmgateway.core.domain.model.TokenUsage;
import dev.asf.platform.kernel.RunId;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class RunAllowanceTest {

    private static final RunId RUN = new RunId(new UUID(0, 1));
    /** A million input tokens of this model cost one dollar. */
    private static final PriceList PRICES = new PriceList(Map.of(
            "claude", new ModelPrice(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE)));

    private final CountDownLatch ledgerAvailable = new CountDownLatch(1);
    private final UsageRecorder usage = new UsageRecorder(
            _ -> {
                if (ledgerAvailable.getCount() > 0) {
                    throw new IllegalStateException("down");
                }
                return true;
            },
            PRICES,
            Clock.systemUTC(),
            Duration.ofMillis(10),
            Duration.ofMillis(10),
            Duration.ofSeconds(1));

    private int checks;
    private boolean unreachable;
    private String runBudget = "6";
    private String recordedCost = "0";

    private final BudgetGuard guard = runId -> {
        checks++;
        if (unreachable) {
            throw new IllegalStateException("down");
        }
        return runId.equals(RUN)
                ? Optional.of(new BudgetCheck(
                        new BigDecimal(runBudget),
                        new BigDecimal(recordedCost),
                        new BigDecimal("40"),
                        new BigDecimal(recordedCost),
                        "claude",
                        "high"))
                : Optional.empty();
    };

    private final RunAllowance allowance = new RunAllowance(guard, usage);

    @AfterEach
    void stopReporting() {
        usage.close();
    }

    @Test
    void asksBeforeEachCallWhileNoUsageWaits() throws Exception {
        ledgerAvailable.countDown();

        allowance.require(RUN);
        call(1);
        awaitDelivery();
        allowance.require(RUN);

        assertEquals(2, checks);
    }

    @Test
    void countsWaitingUsageWithoutCountingItTwice() throws Exception {
        allowance.require(RUN);
        call(4);

        // The usage waits, so what was left counts, less the call.
        allowance.require(RUN);
        call(1);
        allowance.require(RUN);
        assertEquals(1, checks);

        // Once delivered, the recorded cost holds those calls, and they are not taken off a second time.
        ledgerAvailable.countDown();
        awaitDelivery();
        recordedCost = "5";
        allowance.require(RUN);
        assertEquals(2, checks);
        unreachable = true;
        assertDoesNotThrow(() -> allowance.require(RUN));
    }

    @Test
    void anUnreachableControlPlaneAllowsCallsUpToWhatWasLeft() throws Exception {
        ledgerAvailable.countDown();
        recordedCost = "4";
        allowance.require(RUN);
        unreachable = true;

        call(1);
        awaitDelivery();
        allowance.require(RUN);
        call(1);
        awaitDelivery();

        assertRetryable(() -> allowance.require(RUN));
    }

    @Test
    void waitingUsageThatSpendsWhatWasLeftMakesTheCallWait() {
        allowance.require(RUN);
        call(6);

        assertRetryable(() -> allowance.require(RUN));
        assertEquals(1, checks);
    }

    @Test
    void aRunWithoutAnEarlierCheckWaitsForTheControlPlane() {
        unreachable = true;

        assertRetryable(() -> allowance.require(RUN));
    }

    @Test
    void refusesACallAsUsedUpAndSaysHowMuchWasSpent() {
        recordedCost = "6.12";

        var refusal = assertThrows(BudgetUsedUp.class, () -> allowance.require(RUN));

        assertEquals("The budget of this run is used up: $6.12 of $6.00 spent", refusal.getMessage());
    }

    @Test
    void namesTheWorkItemIfBothBudgetsAreUsedUp() {
        recordedCost = "41";

        var refusal = assertThrows(BudgetUsedUp.class, () -> allowance.require(RUN));

        assertEquals("The budget of the work item is used up: $41.00 of $40.00 spent", refusal.getMessage());
    }

    @Test
    void writesAmountsBelowACentInFull() {
        runBudget = "0.001";
        recordedCost = "0.00132";

        var refusal = assertThrows(BudgetUsedUp.class, () -> allowance.require(RUN));

        assertEquals("The budget of this run is used up: $0.00132 of $0.001 spent", refusal.getMessage());
    }

    @Test
    void aRaisedBudgetCountsAtOnce() {
        recordedCost = "6";
        assertThrows(BudgetUsedUp.class, () -> allowance.require(RUN));

        runBudget = "8";

        assertDoesNotThrow(() -> allowance.require(RUN));
    }

    @Test
    void refusesAnUnknownRunForGood() {
        var failure = assertThrows(ModelFailure.class, () -> allowance.require(new RunId(new UUID(0, 2))));

        assertFalse(failure.isRetryable());
    }

    /** Reports a call that cost {@code dollars}. */
    private void call(long dollars) {
        allowance.spent(RUN, usage.record(RUN, List.of(new TokenUsage("claude", dollars * 1_000_000, 0, 0, 0, 0))));
    }

    private void awaitDelivery() throws InterruptedException {
        var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (usage.waits(RUN) && System.nanoTime() < deadline) {
            Thread.sleep(5);
        }
        assertFalse(usage.waits(RUN));
    }

    private static void assertRetryable(Runnable call) {
        assertTrue(assertThrows(ModelFailure.class, call::run).isRetryable());
    }
}
