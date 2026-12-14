package dev.asf.llmgateway.core.domain.model;

import java.math.BigDecimal;
import java.util.Objects;

/** What a model costs, in US dollars per million tokens. */
public record ModelPrice(
        BigDecimal input, BigDecimal cacheWrite5m, BigDecimal cacheWrite1h, BigDecimal cacheRead, BigDecimal output) {

    public ModelPrice {
        for (var price : new BigDecimal[] {input, cacheWrite5m, cacheWrite1h, cacheRead, output}) {
            Objects.requireNonNull(price, "every price of a model is needed");
            if (price.signum() < 0) {
                throw new IllegalArgumentException("A price must not be negative");
            }
        }
    }
}
