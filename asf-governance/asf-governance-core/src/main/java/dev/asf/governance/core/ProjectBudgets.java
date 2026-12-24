package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.BudgetAmounts;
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
