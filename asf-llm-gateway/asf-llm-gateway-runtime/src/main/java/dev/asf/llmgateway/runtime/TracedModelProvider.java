package dev.asf.llmgateway.runtime;

import dev.asf.llmgateway.core.ModelFailure;
import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import dev.asf.llmgateway.core.domain.model.ModelRequest;
import dev.asf.llmgateway.core.domain.model.ModelRoute;
import dev.asf.llmgateway.core.domain.model.PriceList;
import dev.asf.llmgateway.core.domain.model.TokenUsage;
import dev.asf.llmgateway.core.domain.port.ModelProvider;
import dev.asf.platform.observability.OpenSpan;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.observability.Telemetry;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A span for each call to Claude, with what it used and cost over all models that attempted it, following the
 * GenAI conventions without those for prompts and completions.
 */
class TracedModelProvider implements ModelProvider {

    private final ModelProvider provider;
    private final PriceList prices;
    private final Spans spans;

    TracedModelProvider(ModelProvider provider, PriceList prices, Spans spans) {
        this.provider = provider;
        this.prices = prices;
        this.spans = spans;
    }

    @Override
    public ModelAnswer complete(ModelRoute route, ModelRequest request) {
        try (var span = spans.open(Telemetry.CLAUDE_SPAN + " " + route.model())) {
            span.set(Telemetry.OPERATION, Telemetry.CLAUDE_SPAN)
                    .set(Telemetry.PROVIDER, "anthropic")
                    .set(Telemetry.REQUEST_MODEL, route.model());
            try {
                var answer = provider.complete(route, request);
                span.set(Telemetry.MODEL, answer.model());
                used(span, answer.usages());
                return answer;
            } catch (ModelFailure e) {
                // An answer that broke off is billed for what it used.
                used(span, e.usages());
                span.fail(e);
                throw e;
            } catch (RuntimeException e) {
                span.fail(e);
                throw e;
            }
        }
    }

    private void used(OpenSpan span, List<TokenUsage> usages) {
        if (usages.isEmpty()) {
            return;
        }
        span.set(
                Telemetry.INPUT_TOKENS,
                usages.stream()
                        .mapToLong(u -> u.inputTokens()
                                + u.cacheWrite5mTokens()
                                + u.cacheWrite1hTokens()
                                + u.cacheReadTokens())
                        .sum());
        span.set(Telemetry.OUTPUT_TOKENS, usages.stream().mapToLong(TokenUsage::outputTokens).sum());
        usages.stream()
                .map(prices::cost)
                .flatMap(Optional::stream)
                .filter(Objects::nonNull)
                .reduce(BigDecimal::add)
                .ifPresent(cost -> span.set(Telemetry.COST_USD, cost.doubleValue()));
    }
}
