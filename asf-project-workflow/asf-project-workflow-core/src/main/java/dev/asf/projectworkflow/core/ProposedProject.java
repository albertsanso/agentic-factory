package dev.asf.projectworkflow.core;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;

/**
 * The settings of a project as somebody entered them, before anything about them is checked. A text or an amount that
 * is null was not given. {@code workflow} is written as {@code simple@2.0.0}, and {@code approvals} has the lowest
 * tier of each role that the project asks for in addition.
 * {@code iterations} is null if nothing was said about them: then a project keeps what it has, and a new one has
 * continuous flow. Nor does anything change about automatic merging if {@code automaticMerge} is null.
 */
public record ProposedProject(
        String name,
        String riskClass,
        String workflow,
        Set<String> repositories,
        Set<String> members,
        Map<String, Set<String>> approvers,
        Map<String, Integer> approvals,
        BigDecimal workItemBudgetUsd,
        BigDecimal runBudgetUsd,
        ProposedIterations iterations,
        ProposedAutomaticMerge automaticMerge) {

    /** Says nothing about automatic merging. */
    public ProposedProject(
            String name,
            String riskClass,
            String workflow,
            Set<String> repositories,
            Set<String> members,
            Map<String, Set<String>> approvers,
            Map<String, Integer> approvals,
            BigDecimal workItemBudgetUsd,
            BigDecimal runBudgetUsd,
            ProposedIterations iterations) {
        this(name, riskClass, workflow, repositories, members, approvers, approvals, workItemBudgetUsd, runBudgetUsd,
                iterations, null);
    }

    /** Says nothing about iterations. */
    public ProposedProject(
            String name,
            String riskClass,
            String workflow,
            Set<String> repositories,
            Set<String> members,
            Map<String, Set<String>> approvers,
            Map<String, Integer> approvals,
            BigDecimal workItemBudgetUsd,
            BigDecimal runBudgetUsd) {
        this(name, riskClass, workflow, repositories, members, approvers, approvals, workItemBudgetUsd, runBudgetUsd,
                (ProposedIterations) null);
    }

    public ProposedProject {
        repositories = Set.copyOf(repositories);
        members = Set.copyOf(members);
        approvers = Map.copyOf(approvers);
        approvals = Map.copyOf(approvals);
    }
}
