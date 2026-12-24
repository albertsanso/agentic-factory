package dev.asf.workmanagement.core;

import java.math.BigDecimal;
import java.util.List;

/**
 * The iterations of a project, newest first. {@code plannable} says whether the reader can begin the next one, and
 * {@code reason} why the project has none, or is null. {@code usualCostUsd} is what the last finished work items of the
 * project cost, the median of up to 20, or null if none has finished.
 */
public record IterationsView(
        List<IterationSummary> iterations, boolean plannable, String reason, BigDecimal usualCostUsd) {}
