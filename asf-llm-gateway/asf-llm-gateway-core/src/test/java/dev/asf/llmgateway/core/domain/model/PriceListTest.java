package dev.asf.llmgateway.core.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PriceListTest {

    private static final PriceList PRICES = new PriceList(Map.of(
            "claude",
            new ModelPrice(
                    new BigDecimal("4"),
                    new BigDecimal("5"),
                    new BigDecimal("8"),
                    new BigDecimal("0.20"),
                    new BigDecimal("20"))));

    @Test
    void appliesEachOfTheFivePricesWithoutRounding() {
        assertCost("0.000004", usage(1, 0, 0, 0, 0));
        assertCost("0.000005", usage(0, 1, 0, 0, 0));
        assertCost("0.000008", usage(0, 0, 1, 0, 0));
        assertCost("0.00000020", usage(0, 0, 0, 1, 0));
        assertCost("0.000020", usage(0, 0, 0, 0, 1));
        assertCost("37.20000020", usage(1_000_000, 1_000_000, 1_000_000, 1_000_001, 1_000_000));
    }

    @Test
    void hasNoCostForAModelWithoutAPrice() {
        assertEquals(Optional.empty(), PRICES.cost(new TokenUsage("other", 1, 1, 1, 1, 1)));
    }

    private static TokenUsage usage(long input, long write5m, long write1h, long read, long output) {
        return new TokenUsage("claude", input, write5m, write1h, read, output);
    }

    private static void assertCost(String dollars, TokenUsage usage) {
        assertEquals(0, new BigDecimal(dollars).compareTo(PRICES.cost(usage).orElseThrow()), dollars);
    }
}
