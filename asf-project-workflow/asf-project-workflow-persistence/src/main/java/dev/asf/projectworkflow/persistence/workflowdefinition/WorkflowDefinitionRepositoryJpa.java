package dev.asf.projectworkflow.persistence.workflowdefinition;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class WorkflowDefinitionRepositoryJpa implements WorkflowDefinitionRepository {

    private final WorkflowDefinitionRepositoryHelper helper;
    private final WorkflowDefinitionJPAToWorkflowDefinitionMapper toDomain;
    private final WorkflowDefinitionToWorkflowDefinitionJPAMapper toJpa;

    WorkflowDefinitionRepositoryJpa(
            WorkflowDefinitionRepositoryHelper helper,
            WorkflowDefinitionJPAToWorkflowDefinitionMapper toDomain,
            WorkflowDefinitionToWorkflowDefinitionJPAMapper toJpa) {
        this.helper = helper;
        this.toDomain = toDomain;
        this.toJpa = toJpa;
    }

    @Override
    public Optional<WorkflowDefinition> find(WorkflowRef ref) {
        return helper.findById(new WorkflowDefinitionKey(ref.name(), ref.version())).map(toDomain);
    }

    @Override
    public List<String> versions(String name) {
        return helper.findByKeyName(name).stream().map(row -> row.key.version()).toList();
    }

    @Override
    @Transactional
    public void add(List<WorkflowDefinition> definitions) {
        // Flushed at once, so that what refers to the rows can be stored in the same transaction.
        helper.saveAllAndFlush(definitions.stream().map(toJpa).toList());
    }
}
