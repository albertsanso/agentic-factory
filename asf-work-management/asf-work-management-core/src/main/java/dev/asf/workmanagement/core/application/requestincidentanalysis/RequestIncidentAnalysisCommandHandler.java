package dev.asf.workmanagement.core.application.requestincidentanalysis;

import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.WorkKind;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.application.requestdiagnosis.RequestDiagnosisCommand;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RequestIncidentAnalysisCommandHandler extends DomainCommandHandler<RequestIncidentAnalysisCommand> {

    private final WorkItemRepository repository;
    private final Projects projects;
    private final Workflows workflows;
    private final Clock clock;

    public RequestIncidentAnalysisCommandHandler(
            WorkItemRepository repository, Projects projects, Workflows workflows, Clock clock) {
        this.repository = repository;
        this.projects = projects;
        this.workflows = workflows;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RequestIncidentAnalysisCommand command) {
        var id = command.workItemId();
        if (repository.find(id).isPresent()) {
            return DomainCommandResponse.successResponse(id);
        }
        var workflow = workflows.current(WorkKind.INCIDENT).orElse(null);
        if (workflow == null) {
            return DomainCommandResponse.failResponse("No workflow for incidents is configured.");
        }
        var intent = Intent.ofIncident(
                UUID.nameUUIDFromBytes(("incident:" + id).getBytes(StandardCharsets.UTF_8)),
                RequestDiagnosisCommand.FACTORY,
                command.repository(),
                command.description(),
                clock.instant());
        var workItem = WorkItem.createIncident(
                id, intent, projects.ofRepository(command.repository()).key(), workflow.ref(), command.commit());
        repository.create(intent, workItem, () -> {});
        return DomainCommandResponse.successResponse(id);
    }
}
