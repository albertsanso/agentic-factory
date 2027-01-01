package dev.asf.projectworkflow.core.application.setupproject;

import dev.asf.execution.api.SandboxException;
import dev.asf.projectworkflow.core.ProjectChecks;
import dev.asf.projectworkflow.core.ProjectRefusal;
import dev.asf.projectworkflow.core.WeakeningRight;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.port.People;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Who sets up projects is up to the caller; what is accepted follows from {@link ProjectChecks} alone. */
public class SetUpProjectCommandHandler extends DomainCommandHandler<SetUpProjectCommand> {

    private final ProjectRepository projects;
    private final ProjectChecks checks;
    private final People people;

    public SetUpProjectCommandHandler(ProjectRepository projects, ProjectChecks checks, People people) {
        this.projects = projects;
        this.checks = checks;
        this.people = people;
    }

    @Override
    public DomainCommandResponse handle(SetUpProjectCommand command) {
        var merging = command.proposed().automaticMerge();
        if (merging != null && !merging.off()) {
            var refusal = WeakeningRight.refusal(people, command.actor(), "Allowing automatic merging");
            if (refusal.isPresent()) {
                return DomainCommandResponse.failResponse(refusal.get());
            }
        }
        try {
            var findings = checks.checkNew(command.key(), command.proposed());
            if (findings.settings().isEmpty()) {
                return DomainCommandResponse.failResponse(ProjectRefusal.of(findings));
            }
            var project = Project.createNew(
                    new ProjectKey(command.key()), findings.settings().get(), command.actor());
            return switch (projects.add(project)) {
                case SAVED -> DomainCommandResponse.successResponse(command.key());
                // Somebody was faster: the checks now say who has what.
                default -> DomainCommandResponse.failResponse(
                        ProjectRefusal.of(checks.checkNew(command.key(), command.proposed())));
            };
        } catch (SandboxException e) {
            return DomainCommandResponse.failResponse(ProjectRefusal.unavailable());
        }
    }
}
