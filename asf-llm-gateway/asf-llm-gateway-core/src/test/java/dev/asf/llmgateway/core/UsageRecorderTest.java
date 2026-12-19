package dev.asf.llmgateway.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.agentexecution.api.ModelCallUsage;
import dev.asf.agentexecution.api.UsageLedger;
import dev.asf.llmgateway.core.domain.model.ModelPrice;
import dev.asf.llmgateway.core.domain.model.PriceList;
import dev.asf.llmgateway.core.domain.model.TokenUsage;
import dev.asf.platform.kernel.RunId;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(20)
class UsageRecorderTest {

    private static final RunId RUN = new RunId(new UUID(0, 1));
    private static final RunId UNKNOWN = new RunId(new UUID(0, 2));
    private static final List<TokenUsage> USAGE = List.of(new TokenUsage("claude", 1, 0, 0, 0, 0));
    private static final PriceList PRICES = new PriceList(Map.of(
            "claude", new ModelPrice(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE)));

    private final List<ModelCallUsage> attempted = new CopyOnWriteArrayList<>();
    private final List<ModelCallUsage> delivered = new CopyOnWriteArrayList<>();

    @Test
    void reportsACallWithItsTimeAndCost() {
        var recorder = recorder(call -> true);

        recorder.record(RUN, List.of(USAGE.getFirst(), new TokenUsage("unpriced", 2, 3, 4, 5, 6)));
        recorder.close();

        var call = delivered.getFirst();
        assertEquals(RUN, call.runId());
        assertEquals(Instant.EPOCH, call.answeredAt());
        assertEquals(0, new BigDecimal("0.000001").compareTo(call.usages().getFirst().costUsd()));
        assertEquals(new ModelCallUsage.Attempt("unpriced", 2, 3, 4, 5, 6, null), call.usages().getLast());
    }

    @Test
    void reportsWhatWasRedactedAndNothingElse() {
        var recorder = recorder(call -> true);

        recorder.record(RUN, USAGE, List.of(new ModelCallUsage.Redaction("call-1", "github-token")));
        recorder.record(RUN, USAGE);
        recorder.close();

        assertEquals(
                List.of(new ModelCallUsage.Redaction("call-1", "github-token")),
                delivered.getFirst().redactions());
        assertEquals(List.of(), delivered.getLast().redactions());
    }

    @Test
    void repeatsAFailedDeliveryWithTheSameIdWithoutHoldingUpTheCaller() throws Exception {
        var failing = new CountDownLatch(3);
        var available = new CountDownLatch(1);
        var recorder = recorder(call -> {
            failing.countDown();
            if (available.getCount() > 0) {
                throw new IllegalStateException("down");
            }
            return true;
        });

        recorder.record(RUN, USAGE);
        recorder.record(RUN, USAGE);

        assertTrue(failing.await(10, TimeUnit.SECONDS));
        assertEquals(List.of(), delivered);
        available.countDown();
        recorder.close();

        assertEquals(2, delivered.size());
        var first = delivered.getFirst().callId();
        // Every attempt before the success was for the first call, which the second waits behind.
        assertTrue(attempted.subList(0, attempted.size() - 1).stream().allMatch(call -> call.callId().equals(first)));
        assertEquals(delivered.getLast(), attempted.getLast());
    }

    @Test
    void dropsTheUsageOfAnUnknownRunAndDeliversTheNext() {
        var recorder = recorder(call -> !call.runId().equals(UNKNOWN));

        recorder.record(UNKNOWN, USAGE);
        recorder.record(RUN, USAGE);
        recorder.close();

        assertEquals(2, attempted.size());
        assertEquals(List.of(RUN), delivered.stream().map(ModelCallUsage::runId).toList());
    }

    @Test
    void closingGivesUpAfterItsLimit() {
        var recorder = recorder(call -> {
            throw new IllegalStateException("down");
        });
        recorder.record(RUN, USAGE);
        var started = System.nanoTime();

        recorder.close();

        var took = Duration.ofNanos(System.nanoTime() - started);
        assertTrue(took.compareTo(Duration.ofSeconds(5)) < 0, took.toString());
        assertEquals(List.of(), delivered);
    }

    /** {@code accepts} answers for the ledger, or throws to say that it cannot be reached. */
    private UsageRecorder recorder(Predicate<ModelCallUsage> accepts) {
        UsageLedger ledger = call -> {
            attempted.add(call);
            var known = accepts.test(call);
            if (known) {
                delivered.add(call);
            }
            return known;
        };
        return new UsageRecorder(
                ledger,
                PRICES,
                Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
                Duration.ofMillis(10),
                Duration.ofMillis(40),
                Duration.ofSeconds(1));
    }
}
