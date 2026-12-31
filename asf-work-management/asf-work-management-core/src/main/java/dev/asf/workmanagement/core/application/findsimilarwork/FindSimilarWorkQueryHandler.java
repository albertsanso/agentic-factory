package dev.asf.workmanagement.core.application.findsimilarwork;

import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.IntentRejection.RepositoriesUnavailable;
import dev.asf.workmanagement.core.IntentRejection.UnknownRepository;
import dev.asf.workmanagement.core.IntentSimilarity;
import dev.asf.workmanagement.core.OpenWork;
import dev.asf.workmanagement.core.VisibleProjects;
import dev.asf.workmanagement.core.WorkItemKind;
import dev.asf.workmanagement.core.domain.port.OpenWorkList;
import java.util.List;
import java.util.Set;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Answers with a list of {@link OpenWork}, or a refusal, which is why it promises no type. */
public class FindSimilarWorkQueryHandler extends DomainQueryHandler<FindSimilarWorkQuery, Object> {

    private final OpenWorkList openWork;
    private final SandboxApi sandboxes;
    private final Projects projects;
    private final Workflows workflows;

    public FindSimilarWorkQueryHandler(
            OpenWorkList openWork, SandboxApi sandboxes, Projects projects, Workflows workflows) {
        this.openWork = openWork;
        this.sandboxes = sandboxes;
        this.projects = projects;
        this.workflows = workflows;
    }

    @Override
    public DomainQueryResponse<Object> handle(FindSimilarWorkQuery query) {
        try {
            if (!sandboxes.repositories().contains(query.repository())) {
                return DomainQueryResponse.failResponse(new UnknownRepository(query.repository()));
            }
        } catch (SandboxException e) {
            return DomainQueryResponse.failResponse(new RepositoriesUnavailable());
        }
        var access = projects.accessOf(query.user());
        // The same answer as for a repository that does not exist, as when an intent is submitted.
        if (!access.allows(projects.ofRepository(query.repository()).key())) {
            return DomainQueryResponse.failResponse(new UnknownRepository(query.repository()));
        }
        // Work keeps its project when the repository moves to another one. What the caller may not see is left out here,
        // or it would take the place of a match that they may.
        var changes = openWork.of(query.repository(), VisibleProjects.of(access, Set.of())).stream()
                .filter(this::isChange)
                .toList();
        return DomainQueryResponse.sucessResponse(IntentSimilarity.matches(query.text(), changes));
    }

    private boolean isChange(OpenWork work) {
        var stages = workflows.find(work.workflow()).map(CompiledWorkflow::stages).orElse(List.of());
        return WorkItemKind.ofStages(stages) == WorkItemKind.CHANGE;
    }
}
