package dev.asf.workmanagement.core;

import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.domain.model.Capacity;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** The projects that can have requirements, and what holds for their people and workflow. */
public class PlannedProjects {

    private final Projects projects;
    private final Workflows workflows;
    private final BigDecimal workItemBudgetUsd;

    /** {@code workItemBudgetUsd} is the default of the factory. */
    public PlannedProjects(Projects projects, Workflows workflows, BigDecimal workItemBudgetUsd) {
        this.projects = projects;
        this.workflows = workflows;
        this.workItemBudgetUsd = workItemBudgetUsd;
    }

    /** Refuses one that does not exist, whatever its key looks like. */
    public ProjectView find(String key) {
        try {
            return projects.find(key).orElseThrow(PlannedProjects::unknown);
        } catch (IllegalArgumentException e) {
            // No project can have this key.
            throw unknown();
        }
    }

    private static PlanningRefusedException unknown() {
        return PlanningRefusedException.unknown("There is no such project");
    }

    /** As {@link #find}, and refuses the default project. */
    public ProjectView setUp(String key) {
        var project = find(key);
        if (key.equals(ProjectView.DEFAULT)) {
            throw PlanningRefusedException.conflict(
                    "The default project has no requirements: an operator must set up a project first", null);
        }
        return project;
    }

    /** Has the project take on the workflow version that waits for the end of an iteration, if it can now. */
    public void settleWorkflow(String key) {
        projects.settleWorkflow(key);
    }

    /** As {@link #setUp}, and refuses one with continuous flow. */
    public ProjectView iterating(String key) {
        var project = setUp(key);
        if (project.iterations() == null) {
            throw PlanningRefusedException.conflict(
                    "This project works in continuous flow. An operator can choose iterations in its settings", null);
        }
        return project;
    }

    /** What the project sets for an iteration. A work item is expected to cost its budget if nothing else is said. */
    public Capacity capacity(ProjectView project) {
        var settings = project.iterations();
        var cost = settings.costPerWorkItemUsd() != null
                ? settings.costPerWorkItemUsd()
                : project.workItemBudgetUsd() != null ? project.workItemBudgetUsd() : workItemBudgetUsd;
        return new Capacity(
                settings.reviewHours(), settings.agentBudgetUsd(), settings.reviewMinutesPerWorkItem(), cost);
    }

    /** Whether work that follows this version is released, so that its deployments are recorded. */
    public boolean releases(WorkflowRef workflow) {
        return workflows.find(workflow).map(flow -> flow.release() != null).orElse(false);
    }

    /** The roles that approve the scope of an iteration that follows this version; none if it says nothing. */
    public List<String> scopeApprovers(WorkflowRef workflow) {
        return workflows.find(workflow)
                .map(CompiledWorkflow::iterations)
                .map(CompiledWorkflow.Iterations::scopeApprovers)
                .orElse(List.of());
    }

    /** Whether the approval of a scope of an iteration that follows this version, and of its changes, is signed. */
    public boolean scopesNeedSignature(WorkflowRef workflow) {
        return workflows.find(workflow)
                .map(CompiledWorkflow::iterations)
                .map(CompiledWorkflow.Iterations::signature)
                .orElse(false);
    }

    /** Refuses whoever has not this approver role in the project at this moment. */
    public void requireRole(String user, String role, String project) {
        if (role == null || !projects.approverRolesOf(user, project).contains(role)) {
            throw PlanningRefusedException.forbidden(
                    "You do not approve as '%s' in this project".formatted(role));
        }
    }

    /** The roles that approve a change of the scope of an active iteration. */
    public List<String> changeApprovers(WorkflowRef workflow) {
        return workflows.find(workflow)
                .map(CompiledWorkflow::iterations)
                .map(CompiledWorkflow.Iterations::changeApprovers)
                .orElse(List.of());
    }

    public Set<String> approverRolesOf(String user, String project) {
        return projects.approverRolesOf(user, project);
    }

    public boolean sees(String user, String project) {
        return projects.accessOf(user).allows(project);
    }

    public boolean maySubmit(String user, String project) {
        return projects.maySubmit(user, project);
    }

    public boolean owns(String project, String repository) {
        return projects.ofRepository(repository).key().equals(project);
    }

    /** Why work of a requirement cannot follow this version: nothing would link its criteria to tests. */
    public Optional<String> unfit(WorkflowRef workflow) {
        return workflows.find(workflow).filter(CompiledWorkflow::specifies).isPresent()
                ? Optional.empty()
                : Optional.of(("The workflow %s has no stage that writes a specification, so nothing would link the "
                                + "criteria of a requirement to tests")
                        .formatted(workflow));
    }
}
