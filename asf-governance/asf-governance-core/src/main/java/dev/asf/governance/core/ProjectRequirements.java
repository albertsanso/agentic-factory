package dev.asf.governance.core;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.api.ProjectView;
import java.util.Map;

/**
 * What a project adds to the policy: its risk class, which is null for the default project, and the approver roles that
 * it asks for besides, each from its lowest tier on.
 */
public record ProjectRequirements(String riskClass, Map<String, RiskTier> approvals) {

    public static final ProjectRequirements NONE = new ProjectRequirements(null, Map.of());

    public ProjectRequirements {
        approvals = Map.copyOf(approvals);
    }

    public static ProjectRequirements of(ProjectView project) {
        return new ProjectRequirements(project.riskClass(), project.approvals());
    }
}
