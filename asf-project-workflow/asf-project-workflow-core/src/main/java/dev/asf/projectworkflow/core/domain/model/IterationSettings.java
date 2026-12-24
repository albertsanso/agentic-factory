package dev.asf.projectworkflow.core.domain.model;

import java.math.BigDecimal;

/**
 * How a project with timeboxed iterations plans them: their length, the review time of people and the budget of agents
 * for one, and what to expect of a work item. {@code costPerWorkItemUsd} is null for the budget of a work item.
 */
public record IterationSettings(
        int weeks,
        BigDecimal reviewHours,
        BigDecimal agentBudgetUsd,
        int reviewMinutesPerWorkItem,
        BigDecimal costPerWorkItemUsd) {

    public static final int MAX_WEEKS = 12;

    public IterationSettings {
        if (weeks < 1 || weeks > MAX_WEEKS) {
            throw new IllegalArgumentException("An iteration takes from 1 to %d weeks".formatted(MAX_WEEKS));
        }
        requireAboveZero(reviewHours, "The review time of an iteration");
        requireAboveZero(agentBudgetUsd, "The agent budget of an iteration");
        if (reviewMinutesPerWorkItem < 1) {
            throw new IllegalArgumentException("The review time of a work item must be above zero");
        }
        if (costPerWorkItemUsd != null) {
            requireAboveZero(costPerWorkItemUsd, "The expected cost of a work item");
        }
        // So that 40 and 40.00 are the same amount.
        reviewHours = reviewHours.stripTrailingZeros();
        agentBudgetUsd = agentBudgetUsd.stripTrailingZeros();
        costPerWorkItemUsd = costPerWorkItemUsd == null ? null : costPerWorkItemUsd.stripTrailingZeros();
    }

    private static void requireAboveZero(BigDecimal amount, String what) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException(what + " must be above zero");
        }
    }

    /** For the journal. */
    @Override
    public String toString() {
        return "%d weeks, %s hours of review, $%s for agents; a work item takes %d minutes and $%s".formatted(
                weeks,
                reviewHours.toPlainString(),
                agentBudgetUsd.toPlainString(),
                reviewMinutesPerWorkItem,
                costPerWorkItemUsd == null ? "(its budget)" : costPerWorkItemUsd.toPlainString());
    }
}
