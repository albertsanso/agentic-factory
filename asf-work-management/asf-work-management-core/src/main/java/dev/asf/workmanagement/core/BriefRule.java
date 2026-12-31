package dev.asf.workmanagement.core;

import dev.asf.governance.api.ActivePolicy;
import dev.asf.governance.api.PolicyDemands;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Workflows;

/**
 * Whether the brief of a campaign takes the place of the specification of work in a project: not if the risk class of
 * the project demands a specification, or the gate of the stage that writes it needs a signature. The one place that
 * decides it, for the start of work and for what a person is shown before.
 */
public class BriefRule {

    private final Workflows workflows;
    private final ActivePolicy policy;

    public BriefRule(Workflows workflows, ActivePolicy policy) {
        this.workflows = workflows;
        this.policy = policy;
    }

    /** Whether work of a campaign in {@code project} starts from the brief. */
    public boolean fromBrief(ProjectView project) {
        var workflow = workflows.find(project.workflow()).orElseThrow();
        return fromBrief(project, workflow, policy.demands());
    }

    private static boolean fromBrief(ProjectView project, CompiledWorkflow workflow, PolicyDemands demands) {
        if (!workflow.specifies()) {
            return true;
        }
        var demanded = project.riskClass() != null
                && demands.riskClass(project.riskClass()).map(PolicyDemands.RiskClass::specification).orElse(false);
        return !demanded && !workflow.stages().getFirst().gate().signature();
    }
}
