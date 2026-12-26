package dev.asf.governance.core;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.agentexecution.api.RunCosts.RunCost;
import dev.asf.governance.core.domain.model.Budget;
import dev.asf.governance.core.domain.model.BudgetAmounts;
import dev.asf.governance.core.domain.port.BudgetRepository;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.api.WorkItemApi;

/** The budgets of a work item that has none of its own yet: those of its project, or the defaults where it sets none. */
public class ProjectBudgets {

    private final WorkItemApi workItems;
    private final Projects projects;
    private final BudgetAmounts defaults;

    public ProjectBudgets(WorkItemApi workItems, Projects projects, BudgetAmounts defaults) {
        this.workItems = workItems;
        this.projects = projects;
        this.defaults = defaults;
    }

    /**
     * What applies to the work item of {@code run}, which has no budget yet. A replay has the budget of a run of the work
     * item whose run it repeats, as it is now, for the run and in all: it can never spend that work item's money.
     */
    public BudgetAmounts of(RunCost run, RunCosts costs, BudgetRepository budgets) {
        if (run.repeats() == null) {
            return of(run.workItemId());
        }
        var repeated = costs.ofRun(run.repeats())
                .orElseThrow(() -> new IllegalStateException("There is no run " + run.repeats()))
                .workItemId();
        var amounts = budgets.find(repeated).map(Budget::amounts).orElseGet(() -> of(repeated));
        return new BudgetAmounts(amounts.runUsd(), amounts.runUsd());
    }

    /** As the project is now. The defaults for what is no work item, such as a trial of an evaluation. */
    public BudgetAmounts of(WorkItemId id) {
        return workItems.find(id)
                .flatMap(workItem -> projects.find(workItem.project()))
                .map(project -> new BudgetAmounts(
                        project.workItemBudgetUsd() == null ? defaults.workItemUsd() : project.workItemBudgetUsd(),
                        project.runBudgetUsd() == null ? defaults.runUsd() : project.runBudgetUsd()))
                .orElse(defaults);
    }
}
