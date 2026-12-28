package dev.asf.projectworkflow.core.application.retireworkflowversion;

import dev.asf.projectworkflow.core.WorkflowRefusal;
import dev.asf.projectworkflow.core.WorkflowRefusal.Reason;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.WorkflowPublication;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublicationRepository;
import dev.asf.projectworkflow.core.domain.port.WorkflowPublications;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** No project can choose a retired version, and those that follow it and work that has started keep it. */
public class RetireWorkflowVersionCommandHandler extends DomainCommandHandler<RetireWorkflowVersionCommand> {

    private static final int MAX_REASON = 2000;

    private final WorkflowPublicationRepository published;
    private final WorkflowDefinitionRepository definitions;
    private final ProjectRepository projects;
    private final WorkflowPublications publications;
    private final Clock clock;

    public RetireWorkflowVersionCommandHandler(
            WorkflowPublicationRepository published,
            WorkflowDefinitionRepository definitions,
            ProjectRepository projects,
            WorkflowPublications publications,
            Clock clock) {
        this.published = published;
        this.definitions = definitions;
        this.projects = projects;
        this.publications = publications;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RetireWorkflowVersionCommand command) {
        var ref = command.version();
        var publication = published.find(ref).orElse(null);
        if (publication == null) {
            return definitions.find(ref).isPresent()
                    ? refuse(Reason.FILE, "%s comes from a definition file, which decides about it".formatted(ref))
                    : refuse(Reason.UNKNOWN, "There is no workflow version %s".formatted(ref));
        }
        if (publication.retired()) {
            return DomainCommandResponse.successResponse(ref);
        }
        var reason = command.reason() == null ? "" : command.reason().strip();
        if (reason.isEmpty() || reason.length() > MAX_REASON) {
            return refuse(Reason.INVALID, "Retiring a version needs a reason of at most %d characters"
                    .formatted(MAX_REASON));
        }
        var released = projects.all().stream()
                .filter(project -> project.next() != null && project.next().ref().equals(ref))
                .peek(Project::dropWaiting)
                .toList();
        var retired = new WorkflowPublication(
                publication.ref(),
                publication.base(),
                publication.title(),
                publication.use(),
                publication.publishedBy(),
                publication.publishedAt(),
                publication.reason(),
                publication.difference(),
                command.actor(),
                clock.instant(),
                reason);
        return publications.retire(retired, released) == WorkflowPublications.Outcome.STORED
                ? DomainCommandResponse.successResponse(ref)
                : refuse(Reason.OUTDATED, "A project changed while the version was retired: try again");
    }

    private static DomainCommandResponse refuse(Reason reason, String message) {
        return DomainCommandResponse.failResponse(new WorkflowRefusal(reason, message));
    }
}
