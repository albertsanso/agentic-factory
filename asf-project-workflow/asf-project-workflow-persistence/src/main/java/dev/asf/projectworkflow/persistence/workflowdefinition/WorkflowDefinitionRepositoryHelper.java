package dev.asf.projectworkflow.persistence.workflowdefinition;

import org.springframework.data.jpa.repository.JpaRepository;

interface WorkflowDefinitionRepositoryHelper
        extends JpaRepository<WorkflowDefinitionJPA, WorkflowDefinitionKey> {}
