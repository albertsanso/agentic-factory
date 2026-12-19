package dev.asf.workmanagement.core.application.submitintent;

import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.IntentRejection.RepositoriesUnavailable;
import dev.asf.workmanagement.core.IntentRejection.UnknownRepository;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class SubmitIntentCommandHandler extends DomainCommandHandler<SubmitIntentCommand> {

    private final WorkItemRepository repository;
    private final SandboxApi sandboxes;
    private final Workflows workflows;
    private final Clock clock;

    public SubmitIntentCommandHandler(
            WorkItemRepository repository, SandboxApi sandboxes, Workflows workflows, Clock clock) {
        this.repository = repository;
        this.sandboxes = sandboxes;
        this.workflows = workflows;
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
        var intent = Intent.createNew(
                command.channel(), command.requester(), command.repository(), command.text(), clock.instant());
        var workItem = WorkItem.createNew(intent, workflows.current().ref());
        repository.create(intent, workItem);
        return DomainCommandResponse.successResponse(workItem.id());
    }
}
