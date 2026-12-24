package dev.asf.projectworkflow.core;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectBudget;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import java.util.Map;

/** What other contexts need of a project. {@code riskClass} is null for the default one. */
public record ProjectOutline(
        ProjectKey key,
        String name,
        String riskClass,
        WorkflowRef workflow,
        ProjectBudget budget,
        Map<String, RiskTier> approvals) {

    public ProjectOutline {
        approvals = Map.copyOf(approvals);
    }

    public static ProjectOutline of(Project project) {
        var settings = project.settings();
        return new ProjectOutline(
                project.key(),
                settings.name(),
                settings.riskClass(),
                settings.workflow(),
                settings.budget(),
                settings.approvals());
    }

    /** The project of everything that has no other one: it follows the settings of the factory. */
    public static ProjectOutline ofDefault(WorkflowRef current) {
        return new ProjectOutline(
                ProjectKey.DEFAULT, "Default project", null, current, ProjectBudget.DEFAULTS, Map.of());
    }
}
