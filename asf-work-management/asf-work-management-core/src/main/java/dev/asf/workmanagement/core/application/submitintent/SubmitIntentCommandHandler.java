package dev.asf.workmanagement.core.application.submitintent;

import dev.asf.execution.api.SandboxApi;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.core.IntentChecks;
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
        var checked = IntentChecks.check(
                sandboxes, projects, command.requester(), command.repository(), command.urgentReason());
        if (checked.rejection() != null) {
            return DomainCommandResponse.failResponse(checked.rejection());
        }
        var project = checked.project();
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
