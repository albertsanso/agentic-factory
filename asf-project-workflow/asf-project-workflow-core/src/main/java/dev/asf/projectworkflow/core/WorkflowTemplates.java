package dev.asf.projectworkflow.core;

import dev.asf.governance.api.PolicyDemands;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.util.List;
import java.util.SortedMap;

/**
 * The versions that a project can follow, by name and the highest version first, with what the active policy asks for.
 */
public record WorkflowTemplates(PolicyDemands policy, List<Template> templates) {

    public WorkflowTemplates {
        templates = List.copyOf(templates);
    }

    /**
     * {@code description} is null if the file says nothing. {@code approvals} are those of the version, the policy and
     * the class together, and {@code unfit} the reasons why a project of that class cannot choose it.
     */
    public record Template(
            WorkflowDefinition definition,
            WorkflowDescription description,
            SortedMap<String, RiskTier> approvals,
            List<String> unfit,
            boolean fromPortal) {

        public Template {
            unfit = List.copyOf(unfit);
        }
    }
}
