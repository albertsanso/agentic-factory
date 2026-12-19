package dev.asf.llmgateway.core;

import dev.asf.agentexecution.api.ModelCallUsage;
import dev.asf.agentexecution.api.UsageLedger;
import dev.asf.llmgateway.core.domain.model.PriceList;
import dev.asf.llmgateway.core.domain.model.TokenUsage;
import dev.asf.platform.kernel.RunId;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Logs and prices each model call and reports it to the ledger from a thread of its own, so that no answer
 * waits for the control plane. Calls wait in memory, in order, until the ledger takes them.
 */
public class UsageRecorder implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(UsageRecorder.class);

    private final UsageLedger ledger;
    private final PriceList prices;
    private final Clock clock;
    private final Duration firstDelay;
    private final Duration maxDelay;
    private final Duration closeLimit;
    /** An empty entry ends the delivery. */
    private final BlockingQueue<Optional<ModelCallUsage>> queue = new LinkedBlockingQueue<>();

    private final AtomicInteger pending = new AtomicInteger();
    /** The calls of each run that the ledger has not yet taken. */
    private final Map<RunId, Integer> waiting = new ConcurrentHashMap<>();
    private final CountDownLatch closing = new CountDownLatch(1);
    private final Thread delivery;

    public UsageRecorder(UsageLedger ledger, PriceList prices, Clock clock) {
        this(ledger, prices, clock, Duration.ofSeconds(1), Duration.ofSeconds(30), Duration.ofSeconds(5));
    }

    UsageRecorder(
            UsageLedger ledger,
            PriceList prices,
            Clock clock,
            Duration firstDelay,
            Duration maxDelay,
            Duration closeLimit) {
        this.ledger = ledger;
        this.prices = prices;
        this.clock = clock;
        this.firstDelay = firstDelay;
        this.maxDelay = maxDelay;
        this.closeLimit = closeLimit;
        this.delivery = Thread.ofPlatform().name("usage-recorder").daemon().start(this::deliver);
    }

    /** Returns what the call cost, as far as its models have a price. */
    public BigDecimal record(RunId runId, List<TokenUsage> usages) {
        return record(runId, usages, List.of());
    }

    /** As above, and reports what was redacted from the new turns of the call. Never the values. */
    public BigDecimal record(RunId runId, List<TokenUsage> usages, List<ModelCallUsage.Redaction> redactions) {
        return record(runId, usages, redactions, null);
    }

    /**
     * As above, and queues what the call said, if the caller named an attempt ({@code content} is not null). The
     * content is in the report and nowhere else: no log line holds it.
     */
    public BigDecimal record(
            RunId runId,
            List<TokenUsage> usages,
            List<ModelCallUsage.Redaction> redactions,
            ModelCallUsage.Content content) {
        var callId = UUID.randomUUID();
        var attempts = usages.stream().map(usage -> priced(runId, callId, usage)).toList();
        pending.incrementAndGet();
        waiting.merge(runId, 1, Integer::sum);
        queue.add(Optional.of(new ModelCallUsage(callId, runId, clock.instant(), attempts, redactions, content)));
        return attempts.stream()
                .map(ModelCallUsage.Attempt::costUsd)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Whether the ledger has not yet taken the usage of every call of the run. */
    public boolean waits(RunId runId) {
        return waiting.containsKey(runId);
    }

    /** Delivers what waits, for a limited time. */
    @Override
    public void close() {
        closing.countDown();
        queue.add(Optional.empty());
        try {
            delivery.join(closeLimit);
            delivery.interrupt();
        } catch (InterruptedException e) {
            delivery.interrupt();
            Thread.currentThread().interrupt();
        }
        if (pending.get() > 0) {
            log.warn("Stopping with the usage of {} model calls not reported; see the lines above", pending.get());
        }
    }

    private ModelCallUsage.Attempt priced(RunId runId, UUID callId, TokenUsage usage) {
        BigDecimal cost = prices.cost(usage).orElse(null);
        log.info(
                "Run {}: call {}: {} used {} input, {} + {} cache write (5 min + 1 h), {} cache read and {} output"
                        + " tokens, {} USD",
                runId,
                callId,
                usage.model(),
                usage.inputTokens(),
                usage.cacheWrite5mTokens(),
                usage.cacheWrite1hTokens(),
                usage.cacheReadTokens(),
                usage.outputTokens(),
                cost == null ? "unknown" : cost.toPlainString());
        if (cost == null) {
            log.warn("No price for model {}: run {} has usage without a cost", usage.model(), runId);
        }
        return new ModelCallUsage.Attempt(
                usage.model(),
                usage.inputTokens(),
                usage.cacheWrite5mTokens(),
                usage.cacheWrite1hTokens(),
                usage.cacheReadTokens(),
                usage.outputTokens(),
                cost);
    }

    private void deliver() {
        try {
            for (var next = queue.take(); next.isPresent(); next = queue.take()) {
                deliver(next.get());
                pending.decrementAndGet();
                waiting.computeIfPresent(next.get().runId(), (_, calls) -> calls == 1 ? null : calls - 1);
            }
        } catch (InterruptedException e) {
            // Closing gave up on what is left.
        }
    }

    /** Repeats until the ledger answers. */
    private void deliver(ModelCallUsage call) throws InterruptedException {
        var delay = firstDelay;
        while (true) {
            try {
                if (!ledger.record(call)) {
                    log.warn("Run {} is unknown: dropping the usage of call {}", call.runId(), call.callId());
                }
                return;
            } catch (RuntimeException e) {
                log.warn("Cannot report the usage of call {}, trying again: {}", call.callId(), e.toString());
            }
            // Closing cuts a long delay short; after that there is no time for one.
            if (closing.getCount() == 0) {
                Thread.sleep(firstDelay);
            } else if (!closing.await(delay.toMillis(), TimeUnit.MILLISECONDS)) {
                delay = delay.multipliedBy(2).compareTo(maxDelay) < 0 ? delay.multipliedBy(2) : maxDelay;
            }
        }
    }
}
