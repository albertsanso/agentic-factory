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

    /** Null, as false, for a gate without signatures and for every stage without a gate. */
    @Column(name = "gate_signature")
    Boolean gateSignature;

    @Column(name = "exit_checks")
    String exitChecks;

    @Column(name = "exit_fail_on")
    String exitFailOn;

    @Column(name = "exit_min_coverage")
    Integer exitMinCoverage;

    @Column(name = "tasks_max_parallel")
    Integer tasksMaxParallel;
}
