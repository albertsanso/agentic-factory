package dev.asf.projectworkflow.core.application.findworkflowdraft;

import dev.asf.governance.api.ActivePolicy;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.Severity;
import dev.asf.projectworkflow.core.AgentRoles;
import dev.asf.projectworkflow.core.DraftDefinition;
import dev.asf.projectworkflow.core.WorkflowDescription;
import dev.asf.projectworkflow.core.WorkflowDraftDetails;
import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.WorkflowDraft;
import dev.asf.projectworkflow.core.domain.port.People;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDraftRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowText;
import java.util.Arrays;
import java.util.TreeSet;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkflowDraftQueryHandler
        extends DomainQueryHandler<FindWorkflowDraftQuery, WorkflowDraftDetails> {

    private final WorkflowDraftRepository drafts;
    private final WorkflowDefinitionRepository published;
    private final WorkflowText text;
    private final AgentRoles roles;
    private final ActivePolicy policy;
    private final People people;
    private final ProjectRepository projects;

    public FindWorkflowDraftQueryHandler(
            WorkflowDraftRepository drafts,
            WorkflowDefinitionRepository published,
            WorkflowText text,
            AgentRoles roles,
            ActivePolicy policy,
            People people,
            ProjectRepository projects) {
        this.drafts = drafts;
        this.published = published;
        this.text = text;
        this.roles = roles;
        this.policy = policy;
        this.people = people;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<WorkflowDraftDetails> handle(FindWorkflowDraftQuery query) {
        return drafts.find(query.name())
                .map(draft -> DomainQueryResponse.sucessResponse(
                        new WorkflowDraftDetails(draft, text(draft), choices())))
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }

    private String text(WorkflowDraft draft) {
        var definition = DraftDefinition.of(draft, published).definition();
        if (definition == null) {
            return null;
        }
        var described = draft.title() == null || draft.title().isBlank()
                        || draft.use() == null || draft.use().isBlank()
                ? null
                : new WorkflowDescription(draft.title().strip(), draft.use().strip());
        return text.write(definition, described);
    }

    private WorkflowDraftDetails.Choices choices() {
        var demands = policy.demands();
        var approvers = new TreeSet<>(demands.approvals().keySet());
        demands.classes().forEach(riskClass -> approvers.addAll(riskClass.approvals().keySet()));
        people.all().forEach(person -> approvers.addAll(person.approverRoles()));
        approvers.remove(Gate.REQUESTER);
        return new WorkflowDraftDetails.Choices(
                new TreeSet<>(roles.all()),
                new TreeSet<>(roles.keeping()),
                new TreeSet<>(roles.specifying()),
                new TreeSet<>(roles.planning()),
                Arrays.stream(QualityCheck.values()).map(QualityCheck::label).toList(),
                Arrays.stream(Severity.values()).map(Severity::label).toList(),
                approvers.stream().toList(),
                projects.all().stream()
                        .map(project -> new WorkflowDraftDetails.ProjectChoice(
                                project.key().value(),
                                project.settings().name(),
                                project.settings().workflow().toString()))
                        .toList());
    }
}
