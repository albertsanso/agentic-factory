package dev.asf.projectworkflow.persistence.workflowdefinition;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Persistable;

/** Row of {@code project_workflow.workflow_definition}. */
@Entity
@Table(name = "workflow_definition", schema = "project_workflow")
class WorkflowDefinitionJPA implements Persistable<WorkflowDefinitionKey> {

    @EmbeddedId
    WorkflowDefinitionKey key;

    String result;

    /** Null if the definition names no stage for feedback. */
    @Column(name = "feedback_to")
    String feedbackTo;

    /** Null if the definition says nothing about iterations, and so are the two that follow. */
    @Column(name = "iterations_required")
    Boolean iterationsRequired;

    @Column(name = "scope_approvers")
    String[] scopeApprovers;

    @Column(name = "change_approvers")
    String[] changeApprovers;

    @Column(name = "scope_signature")
    Boolean scopeSignature;

    /** Null if the definition says nothing about releases, and so are the two that follow. */
    @Column(name = "release_approvers")
    String[] releaseApprovers;

    @Column(name = "release_signature")
    Boolean releaseSignature;

    @Column(name = "release_audit_pack")
    Boolean releaseAuditPack;

    /** Eager: the row is mapped after the persistence context is gone. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "workflow_stage",
            schema = "project_workflow",
            joinColumns = {
                @JoinColumn(name = "workflow_name", referencedColumnName = "name"),
                @JoinColumn(name = "workflow_version", referencedColumnName = "version")
            })
    @OrderColumn(name = "position")
    List<WorkflowStageJPA> stages = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "workflow_gate_approver",
            schema = "project_workflow",
            joinColumns = {
                @JoinColumn(name = "workflow_name", referencedColumnName = "name"),
                @JoinColumn(name = "workflow_version", referencedColumnName = "version")
            })
    Set<WorkflowGateApproverJPA> approvers = new HashSet<>();

    @Override
    public WorkflowDefinitionKey getId() {
        return key;
    }

    /** Saving only ever inserts, so that a stored version cannot be overwritten. */
    @Override
    public boolean isNew() {
        return true;
    }
}
