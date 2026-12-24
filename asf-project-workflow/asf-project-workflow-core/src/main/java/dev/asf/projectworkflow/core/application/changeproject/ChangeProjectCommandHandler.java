package dev.asf.projectworkflow.core.application.changeproject;

import dev.asf.execution.api.SandboxException;
import dev.asf.projectworkflow.core.ProjectChecks;
import dev.asf.projectworkflow.core.ProjectRefusal;
import dev.asf.projectworkflow.core.ProjectRefusal.Reason;
import dev.asf.projectworkflow.core.ProposedProject;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.port.People;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import java.util.Optional;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** A change that can weaken the project needs a person who also decides about policies. */
public class ChangeProjectCommandHandler extends DomainCommandHandler<ChangeProjectCommand> {

    /** Fixed, as for the activation of a policy: a setting for it would be a way around it. */
    private static final String SECURITY = "security";

    private final ProjectRepository projects;
    private final ProjectChecks checks;
    private final People people;

    public ChangeProjectCommandHandler(ProjectRepository projects, ProjectChecks checks, People people) {
        this.projects = projects;
        this.checks = checks;
        this.people = people;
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
        var weakening = weakening(project, command.proposed());
        // By the user configuration, not by the project: nobody gives themselves this right.
        if (weakening.isPresent() && people.find(command.actor())
                .filter(person -> person.approverRoles().contains(SECURITY))
                .isEmpty()) {
            return refuse(Reason.NEEDS_SECURITY, weakening.get()
                    + " needs an operator who also has the approver role '%s'".formatted(SECURITY));
        }
        try {
            var findings = checks.checkChange(project, command.proposed());
            if (findings.settings().isEmpty()) {
                return DomainCommandResponse.failResponse(ProjectRefusal.of(findings));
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
        return proposed.repositories().containsAll(settings.repositories())
                ? Optional.empty()
                : Optional.of("Taking a repository out of a project");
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
