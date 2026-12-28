package dev.asf.projectworkflow.core.application.settleworkflow;

import dev.asf.projectworkflow.core.ChoosableVersions;
import dev.asf.projectworkflow.core.ProjectChecks;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.workmanagement.api.IterationApi;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** A project that no longer fits keeps its version, and goes on showing the one that waits. */
public class SettleWorkflowCommandHandler extends DomainCommandHandler<SettleWorkflowCommand> {

    private final ProjectRepository projects;
    private final ChoosableVersions versions;
    private final ProjectChecks checks;
    private final IterationApi iterations;

    public SettleWorkflowCommandHandler(
            ProjectRepository projects, ChoosableVersions versions, ProjectChecks checks, IterationApi iterations) {
        this.projects = projects;
        this.versions = versions;
        this.checks = checks;
        this.iterations = iterations;
    }

    @Override
    public DomainCommandResponse handle(SettleWorkflowCommand command) {
        var key = new ProjectKey(command.project());
        var project = key.isDefault() ? null : projects.find(key).orElse(null);
        if (project == null || project.next() == null || iterations.running(command.project()).isPresent()) {
            return DomainCommandResponse.successResponse(command.project());
        }
        var definition = versions.find(project.next().ref());
        if (definition.isEmpty() || !fits(project, definition.get())) {
            return DomainCommandResponse.successResponse(command.project());
        }
        project.settle();
        return projects.update(project) == ProjectRepository.Saved.SAVED
                ? DomainCommandResponse.successResponse(command.project())
                : DomainCommandResponse.failResponse(
                        "The project '%s' changed while its workflow was set".formatted(command.project()));
    }

    private boolean fits(Project project, dev.asf.projectworkflow.core.domain.model.WorkflowDefinition definition) {
        return checks.checkFollowing(project, definition).problems().isEmpty();
    }
}
