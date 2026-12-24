package dev.asf.workmanagement.core.application.submitintent;

import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.core.IntentRejection.RepositoriesUnavailable;
import dev.asf.workmanagement.core.IntentRejection.UnknownRepository;
import dev.asf.workmanagement.core.IntentRejection.UrgentReasonMissing;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class SubmitIntentCommandHandler extends DomainCommandHandler<SubmitIntentCommand> {

    private final WorkItemRepository repository;
    private final SandboxApi sandboxes;
    private final Projects projects;
    private final Clock clock;

    public SubmitIntentCommandHandler(
            WorkItemRepository repository, SandboxApi sandboxes, Projects projects, Clock clock) {
        this.repository = repository;
        this.sandboxes = sandboxes;
        this.projects = projects;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(SubmitIntentCommand command) {
        try {
            if (!sandboxes.repositories().contains(command.repository())) {
                return DomainCommandResponse.failResponse(new UnknownRepository(command.repository()));
            }
        } catch (SandboxException e) {
            return DomainCommandResponse.failResponse(new RepositoriesUnavailable());
        }
        var project = projects.ofRepository(command.repository());
        // The same answer as for a repository that does not exist.
        if (!projects.accessOf(command.requester()).allows(project.key())) {
            return DomainCommandResponse.failResponse(new UnknownRepository(command.repository()));
        }
        if (project.iterations() != null
                && project.iterations().required()
                && (command.urgentReason() == null || command.urgentReason().isBlank())) {
            return DomainCommandResponse.failResponse(new UrgentReasonMissing(project.key()));
        }
        var intent = Intent.createNew(
                command.channel(),
                command.requester(),
                command.repository(),
                command.text(),
                clock.instant(),
                command.urgentReason());
        var workItem = WorkItem.createNew(intent, project.key(), project.workflow());
        repository.create(intent, workItem);
        return DomainCommandResponse.successResponse(workItem.id());
    }
}
