package dev.asf.projectworkflow.core;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.AutomaticMerge;
import dev.asf.projectworkflow.core.domain.model.IterationRules;
import dev.asf.projectworkflow.core.domain.model.IterationSettings;
import dev.asf.projectworkflow.core.domain.model.Project;
import dev.asf.projectworkflow.core.domain.model.ProjectBudget;
import dev.asf.projectworkflow.core.domain.model.ProjectKey;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.util.Map;
import java.util.Optional;

/**
 * What other contexts need of a project. {@code riskClass} is null for the default one, and
 * {@code iterations} for one with continuous flow. The default project never iterates, whatever its workflow says.
 */
public record ProjectOutline(
        ProjectKey key,
        String name,
        String riskClass,
        WorkflowRef workflow,
        ProjectBudget budget,
        Map<String, RiskTier> approvals,
        IterationSettings iterations,
        boolean iterationsRequired,
        AutomaticMerge automaticMerge) {

    public ProjectOutline {
        approvals = Map.copyOf(approvals);
    }

    /** {@code workflow} is the version that the project follows, if it was published here. */
    public static ProjectOutline of(Project project, Optional<WorkflowDefinition> workflow) {
        var settings = project.settings();
        return new ProjectOutline(
                project.key(),
                settings.name(),
                settings.riskClass(),
                settings.workflow(),
                settings.budget(),
                settings.approvals(),
                settings.iterations(),
                workflow.map(WorkflowDefinition::iterations).filter(IterationRules::required).isPresent(),
                settings.automaticMerge());
    }

    /** The project of everything that has no other one: it follows the settings of the factory. */
    public static ProjectOutline ofDefault(WorkflowRef current) {
        return new ProjectOutline(
                ProjectKey.DEFAULT, "Default project", null, current, ProjectBudget.DEFAULTS, Map.of(), null, false,
                null);
    }
}
