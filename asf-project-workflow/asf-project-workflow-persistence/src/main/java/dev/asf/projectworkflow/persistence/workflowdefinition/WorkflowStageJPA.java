package dev.asf.projectworkflow.persistence.workflowdefinition;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Row of {@code project_workflow.workflow_stage}. */
@Embeddable
class WorkflowStageJPA {

    @Column(name = "stage_id", nullable = false)
    String stageId;

    @Column(name = "agent_role", nullable = false)
    String agentRole;

    @Column(name = "rework_stage")
    String reworkStage;

    @Column(name = "rework_max_rounds")
    Integer reworkMaxRounds;

    @Column(name = "gate_return_to")
    String gateReturnTo;
}
