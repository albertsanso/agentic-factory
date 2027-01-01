package dev.asf.workmanagement.core.application.submitissueintent;

import dev.asf.execution.api.SandboxApi;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.core.IntentChecks;
import dev.asf.workmanagement.core.IntentRejection;
import dev.asf.workmanagement.core.IntentText;
import dev.asf.workmanagement.core.IssueRefusal;
import dev.asf.workmanagement.core.IssueText;
import dev.asf.workmanagement.core.IssueWorkIds;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class SubmitIssueIntentCommandHandler extends DomainCommandHandler<SubmitIssueIntentCommand> {

    private final WorkItemRepository repository;
    private final SandboxApi sandboxes;
    private final Projects projects;
    private final Clock clock;

    public SubmitIssueIntentCommandHandler(
            WorkItemRepository repository, SandboxApi sandboxes, Projects projects, Clock clock) {
        this.repository = repository;
        this.sandboxes = sandboxes;
        this.projects = projects;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(SubmitIssueIntentCommand command) {
        var id = IssueWorkIds.workItem(command.label());
        // Before every check: what has started is not refused when it is seen again.
        if (repository.find(id).isPresent()) {
            return DomainCommandResponse.successResponse(id);
        }
        var project = projects.ofRepository(command.repository());
        if (!projects.maySubmit(command.requester(), project.key())) {
            return DomainCommandResponse.failResponse(IssueRefusal.NOT_ALLOWED);
        }
        var checked = IntentChecks.check(sandboxes, projects, command.requester(), command.repository(), null);
        if (checked.rejection() != null) {
            return DomainCommandResponse.failResponse(switch (checked.rejection()) {
                case IntentRejection.UnknownRepository unknown -> IssueRefusal.NOT_ALLOWED;
                case IntentRejection.UrgentReasonMissing missing -> IssueRefusal.ITERATION_REQUIRED;
                case IntentRejection.RepositoriesUnavailable unavailable -> IssueRefusal.UNAVAILABLE;
            });
        }
        var title = IssueText.clean(command.title());
        var description = IssueText.clean(command.description());
        var number = command.issue().number();
        var issueText = (title + "\n\n" + description).strip();
        var intent = Intent.ofIssue(
                IssueWorkIds.intent(command.label()),
                command.requester(),
                command.repository(),
                IntentText.ofIssue(number, title, description),
                issueText.isEmpty() ? "Issue " + number : issueText,
                command.issue(),
                clock.instant());
        repository.create(intent, WorkItem.createForIssue(id, intent, project.key(), project.workflow()));
        return DomainCommandResponse.successResponse(id);
    }
}
