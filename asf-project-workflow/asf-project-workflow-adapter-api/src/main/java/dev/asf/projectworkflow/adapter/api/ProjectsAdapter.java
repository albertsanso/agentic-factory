package dev.asf.projectworkflow.adapter.api;

import dev.asf.projectworkflow.api.ProjectAccess;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.core.ProjectOutline;
import dev.asf.projectworkflow.core.application.findapproverroles.FindApproverRolesQuery;
import dev.asf.projectworkflow.core.application.findmaysubmit.FindMaySubmitQuery;
import dev.asf.projectworkflow.core.application.findprojectaccess.FindProjectAccessQuery;
import dev.asf.projectworkflow.core.application.findprojectofrepository.FindProjectOfRepositoryQuery;
import dev.asf.projectworkflow.core.application.findprojectoutline.FindProjectOutlineQuery;
import dev.asf.projectworkflow.core.application.findriskclassesinuse.FindRiskClassesInUseQuery;
import dev.asf.projectworkflow.core.application.settleworkflow.SettleWorkflowCommand;
import dev.asf.projectworkflow.core.application.findprojectrepositories.FindProjectRepositoriesQuery;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link Projects} to other contexts in the same process. */
public class ProjectsAdapter implements Projects {

    private final QueryBus queries;
    private final CommandBus commands;

    public ProjectsAdapter(QueryBus queries, CommandBus commands) {
        this.queries = queries;
        this.commands = commands;
    }

    @Override
    public void settleWorkflow(String project) {
        var response = commands.push(new SettleWorkflowCommand(project));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
    }

    @Override
    public ProjectView ofRepository(String repository) {
        DomainQueryResponse<ProjectOutline> response = queries.push(new FindProjectOfRepositoryQuery(repository));
        return view(response.getResponse());
    }

    @Override
    public Optional<ProjectView> find(String key) {
        ProjectKey valid;
        try {
            valid = new ProjectKey(key);
        } catch (IllegalArgumentException _) {
            // No project has a key that is none, such as the one that stands in for a project that somebody may not see.
            return Optional.empty();
        }
        DomainQueryResponse<ProjectOutline> response = queries.push(new FindProjectOutlineQuery(valid));
        return response.isSuccess() ? Optional.of(view(response.getResponse())) : Optional.empty();
    }

    @Override
    public ProjectAccess accessOf(String user) {
        DomainQueryResponse<dev.asf.projectworkflow.core.ProjectAccess> response =
                queries.push(new FindProjectAccessQuery(user));
        var access = response.getResponse();
        return new ProjectAccess(
                access.every(), access.keys().stream().map(ProjectKey::value).collect(Collectors.toSet()));
    }

    @Override
    public boolean maySubmit(String user, String project) {
        DomainQueryResponse<Boolean> response = queries.push(new FindMaySubmitQuery(user, new ProjectKey(project)));
        return response.getResponse();
    }

    @Override
    public Set<String> repositoriesOf(String project) {
        DomainQueryResponse<Set<String>> response =
                queries.push(new FindProjectRepositoriesQuery(new ProjectKey(project)));
        return response.getResponse();
    }

    @Override
    public Set<String> approverRolesOf(String user, String project) {
        DomainQueryResponse<Set<String>> response =
                queries.push(new FindApproverRolesQuery(user, new ProjectKey(project)));
        return response.getResponse();
    }

    @Override
    public Set<String> riskClassesInUse() {
        DomainQueryResponse<Set<String>> response = queries.push(new FindRiskClassesInUseQuery());
        return response.getResponse();
    }

    private static ProjectView view(ProjectOutline project) {
        return new ProjectView(
                project.key().value(),
                project.name(),
                project.riskClass(),
                project.workflow(),
                project.budget().workItemUsd(),
                project.budget().runUsd(),
                project.approvals(),
                project.iterations() == null
                        ? null
                        : new ProjectView.Iterations(
                                project.iterationsRequired(),
                                project.iterations().weeks(),
                                project.iterations().reviewHours(),
                                project.iterations().agentBudgetUsd(),
                                project.iterations().reviewMinutesPerWorkItem(),
                                project.iterations().costPerWorkItemUsd()),
                project.automaticMerge() == null
                        ? null
                        : new ProjectView.AutomaticMerge(
                                project.automaticMerge().highestTier(), project.automaticMerge().reviewShare()));
    }
}
