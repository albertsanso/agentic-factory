package dev.asf.llmgateway.core.domain.model;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

/** The prices of the models, by their names. */
public record PriceList(Map<String, ModelPrice> prices) {

    public PriceList {
        prices = Map.copyOf(prices);
    }

    public boolean has(String model) {
        return prices.containsKey(model);
    }

    /** In US dollars and not rounded. Empty if the model has no price. */
    public Optional<BigDecimal> cost(TokenUsage usage) {
        return Optional.ofNullable(prices.get(usage.model()))
                .map(price -> times(price.input(), usage.inputTokens())
                        .add(times(price.cacheWrite5m(), usage.cacheWrite5mTokens()))
                        .add(times(price.cacheWrite1h(), usage.cacheWrite1hTokens()))
                        .add(times(price.cacheRead(), usage.cacheReadTokens()))
                        .add(times(price.output(), usage.outputTokens()))
                        .movePointLeft(6));
    }

    private static BigDecimal times(BigDecimal price, long tokens) {
        return price.multiply(BigDecimal.valueOf(tokens));
    }
}
