package dev.asf.projectworkflow.persistence.workflowdefinition;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.Objects;

/** Row of {@code project_workflow.workflow_gate_approver}. */
@Embeddable
class WorkflowGateApproverJPA {

    /** That of the stage in the workflow. */
    @Column(name = "position", nullable = false)
    int position;

    @Column(name = "role", nullable = false)
    String role;

    @Column(name = "tier", nullable = false)
    int tier;

    @Override
    public boolean equals(Object other) {
        return other instanceof WorkflowGateApproverJPA approver
                && position == approver.position
                && tier == approver.tier
                && Objects.equals(role, approver.role);
    }

    @Override
    public int hashCode() {
        return Objects.hash(position, role, tier);
    }
}
