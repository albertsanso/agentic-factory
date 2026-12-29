package dev.asf.workmanagement.core.application.requestdiagnosis;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.Diagnosability;
import dev.asf.changedelivery.api.DiagnosisOpening;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.WorkKind;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.DiagnosisRejection;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * A request of a person is checked at once, so that they learn of a mistake. A diagnosis of a watched branch is
 * made once for its event; the branch may have one already, and then nothing is made.
 */
public class RequestDiagnosisCommandHandler extends DomainCommandHandler<RequestDiagnosisCommand> {

    private final WorkItemRepository repository;
    private final ChangeDeliveryApi delivery;
    private final Projects projects;
    private final Workflows workflows;
    private final Clock clock;

    public RequestDiagnosisCommandHandler(
            WorkItemRepository repository, ChangeDeliveryApi delivery, Projects projects, Workflows workflows,
            Clock clock) {
        this.repository = repository;
        this.delivery = delivery;
        this.projects = projects;
        this.workflows = workflows;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RequestDiagnosisCommand command) {
        var automatic = command.pullRequest() == null;
        if (automatic && repository.find(command.id()).isPresent()) {
            return DomainCommandResponse.successResponse(command.id());
        }
        var workflow = workflows.current(WorkKind.DIAGNOSIS).orElse(null);
        if (workflow == null) {
            return refused(new DiagnosisRejection.Refused(
                    "Failed builds cannot be diagnosed: no workflow for diagnoses is configured."));
        }
        var project = projects.ofRepository(command.repository()).key();
        if (!automatic && !projects.accessOf(command.requester()).allows(project)) {
            // The same answer as for a repository that change delivery does not know.
            return refused(new DiagnosisRejection.Invalid(
                    "The repository '%s' is not configured for pull requests.".formatted(command.repository())));
        }
        if (automatic) {
            return create(
                    command, project, workflow, command.id(), command.commit(), null,
                    "Diagnose the broken build of the branch %s of %s".formatted(
                            command.branch(), command.repository()));
        }
        var number = command.pullRequest();
        return switch (delivery.diagnosability(command.repository(), number)) {
            case Diagnosability.Unavailable() -> refused(new DiagnosisRejection.Unavailable());
            case Diagnosability.Refused(var kind, var reason) -> refused(switch (kind) {
                case NOT_CONFIGURED, NOT_FOUND -> new DiagnosisRejection.Invalid(reason);
                case NOT_OPEN, FORK, OF_THE_FACTORY, IN_PROGRESS, RUNNING, NOTHING_FAILED ->
                    new DiagnosisRejection.Refused(reason);
            });
            case Diagnosability.Diagnosable(var url, var commit) -> create(
                    command, project, workflow, new WorkItemId(UUID.randomUUID()), commit, url,
                    "Diagnose the failed build of pull request #%d of %s: %s"
                            .formatted(number, command.repository(), url));
        };
    }

    private DomainCommandResponse create(
            RequestDiagnosisCommand command,
            String project,
            CompiledWorkflow workflow,
            WorkItemId id,
            String commit,
            String url,
            String text) {
        var intentId = UUID.nameUUIDFromBytes(("diagnosis:" + id).getBytes(StandardCharsets.UTF_8));
        var intent = Intent.ofDiagnosis(
                intentId, command.channel(), command.requester(), command.repository(),
                text + ", commit " + commit, clock.instant());
        var workItem = WorkItem.createDiagnosis(
                id, intent, project, workflow.ref(), commit, command.pullRequest(), url);
        try {
            repository.create(intent, workItem, () -> delivery
                    .openDiagnosis(new DiagnosisOpening(
                            workItem.id(), command.repository(), commit, command.pullRequest(), url,
                            command.branch(), command.sinceCommit()))
                    .ifPresent(other -> {
                        throw new InProgress(other);
                    }));
        } catch (InProgress e) {
            return command.pullRequest() == null
                    // The branch is diagnosed already.
                    ? DomainCommandResponse.successResponse(e.other)
                    : refused(new DiagnosisRejection.Refused("The build of pull request " + command.pullRequest()
                            + " is diagnosed already, by work item " + e.other + "."));
        }
        return DomainCommandResponse.successResponse(workItem.id());
    }

    private static DomainCommandResponse refused(DiagnosisRejection rejection) {
        return DomainCommandResponse.failResponse(rejection);
    }

    /** Undoes the creation of the work item. */
    private static final class InProgress extends RuntimeException {

        private final transient WorkItemId other;

        InProgress(WorkItemId other) {
            this.other = other;
        }
    }
}
