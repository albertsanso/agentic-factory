package dev.asf.projectworkflow.core.application.changeproject;

import dev.asf.execution.api.SandboxException;
import dev.asf.projectworkflow.core.ProjectChecks;
import dev.asf.projectworkflow.core.ProjectRefusal;
import dev.asf.projectworkflow.core.ProjectRefusal.Reason;
import dev.asf.projectworkflow.core.ProposedProject;
import dev.asf.projectworkflow.core.WeakeningRight;
import dev.asf.projectworkflow.core.domain.model.AutomaticMerge;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.port.People;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.projectworkflow.core.domain.model.ProjectSettings;
import dev.asf.workmanagement.api.IterationApi;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** A change that can weaken the project needs a person who also decides about policies. */
public class ChangeProjectCommandHandler extends DomainCommandHandler<ChangeProjectCommand> {

    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("d MMMM uuuu", Locale.ENGLISH).withZone(ZoneOffset.UTC);

    private final ProjectRepository projects;
    private final ProjectChecks checks;
    private final People people;
    private final IterationApi iterations;

    public ChangeProjectCommandHandler(
            ProjectRepository projects, ProjectChecks checks, People people, IterationApi iterations) {
        this.projects = projects;
        this.checks = checks;
        this.people = people;
        this.iterations = iterations;
    }

    @Override
    public DomainCommandResponse handle(ChangeProjectCommand command) {
        var project = find(command.key()).orElse(null);
        if (project == null) {
            return refuse(Reason.UNKNOWN, "There is no project '%s'".formatted(command.key()));
        }
        if (project.revision() != command.revision()) {
            return outdated(command.key());
        }
        var refusal = weakening(project, command.proposed())
                .flatMap(weakening -> WeakeningRight.refusal(people, command.actor(), weakening));
        if (refusal.isPresent()) {
            return DomainCommandResponse.failResponse(refusal.get());
        }
        try {
            var findings = checks.checkChange(project, command.proposed());
            if (findings.settings().isEmpty()) {
                return DomainCommandResponse.failResponse(ProjectRefusal.of(findings));
            }
            var held = heldByAnIteration(project, findings.settings().get());
            if (held.isPresent()) {
                return refuse(Reason.ITERATING, held.get());
            }
            project.change(findings.settings().get(), command.actor());
            if (project.getEvents().isEmpty()) {
                return DomainCommandResponse.successResponse(command.key());
            }
            return switch (projects.update(project)) {
                case SAVED -> DomainCommandResponse.successResponse(command.key());
                case OUTDATED -> outdated(command.key());
                default -> DomainCommandResponse.failResponse(
                        ProjectRefusal.of(checks.checkChange(project, command.proposed())));
            };
        } catch (SandboxException e) {
            return DomainCommandResponse.failResponse(ProjectRefusal.unavailable());
        }
    }

    private Optional<Project> find(String key) {
        try {
            return projects.find(new ProjectKey(key));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** What of the change can weaken the project, in words. A class that is missing is refused by the checks. */
    private static Optional<String> weakening(Project project, ProposedProject proposed) {
        var settings = project.settings();
        if (proposed.riskClass() != null && !proposed.riskClass().equals(settings.riskClass())) {
            return Optional.of("Changing the risk class of a project");
        }
        if (!proposed.repositories().containsAll(settings.repositories())) {
            return Optional.of("Taking a repository out of a project");
        }
        var merging = proposed.automaticMerge();
        if (merging == null || merging.off()) {
            return Optional.empty();
        }
        var current = settings.automaticMerge();
        if (current == null) {
            return Optional.of("Allowing automatic merging");
        }
        if (merging.highestTier() != null && merging.highestTier() > current.highestTier()) {
            return Optional.of("Raising the tier up to which changes merge without a person");
        }
        var share = merging.reviewShare() == null ? AutomaticMerge.WHOLE_SHARE : merging.reviewShare();
        return share < current.reviewShare()
                ? Optional.of("Lowering the share of merges that people review")
                : Optional.empty();
    }

    /**
     * An iteration keeps the version that it started with, so its project switches only between iterations. If one
     * starts at this very moment, nothing breaks for the same reason.
     */
    private Optional<String> heldByAnIteration(Project project, ProjectSettings changed) {
        var settings = project.settings();
        var switches = !settings.workflow().equals(changed.workflow())
                || (settings.iterations() == null) != (changed.iterations() == null);
        return switches
                ? iterations.running(project.key().value())
                        .map(running -> ("The workflow of the project and how it iterates can change once iteration %d, "
                                        + "%s, is closed")
                                .formatted(
                                        running.number(),
                                        running.inReview()
                                                ? "which is in review"
                                                : "which ends on " + DAY.format(running.endsAt())))
                : Optional.empty();
    }

    private static DomainCommandResponse outdated(String key) {
        return refuse(
                Reason.OUTDATED,
                "Somebody changed the project '%s' after you had read it: read it again".formatted(key));
    }

    private static DomainCommandResponse refuse(Reason reason, String message) {
        return DomainCommandResponse.failResponse(new ProjectRefusal(reason, message));
    }
}
