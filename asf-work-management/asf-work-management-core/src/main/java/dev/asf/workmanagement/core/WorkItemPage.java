package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.RiskTier;
import java.math.BigDecimal;
import java.util.List;

/** Work items, newest first. {@code next} is the place after the last one, or null if there are no more. */
public record WorkItemPage(List<Entry> items, PageStart next) {

    /** {@code tier} is null without a risk assessment, and {@code cost} without a run. */
    public record Entry(WorkItemSummary workItem, RiskTier tier, Cost cost) {}

    /** {@code complete} is false if a model call had no known price. */
    public record Cost(BigDecimal usd, boolean complete) {}
}
