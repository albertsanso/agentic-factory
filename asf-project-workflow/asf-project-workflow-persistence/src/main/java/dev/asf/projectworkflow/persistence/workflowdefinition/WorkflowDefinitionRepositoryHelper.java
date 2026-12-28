package dev.asf.projectworkflow.persistence.workflowdefinition;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface WorkflowDefinitionRepositoryHelper
        extends JpaRepository<WorkflowDefinitionJPA, WorkflowDefinitionKey> {

    List<WorkflowDefinitionJPA> findByKeyName(String name);
}
