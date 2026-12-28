package dev.asf.projectworkflow.core.application;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.port.WorkflowDefinitionRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class InMemoryWorkflowDefinitions implements WorkflowDefinitionRepository {

    public final Map<WorkflowRef, WorkflowDefinition> stored = new LinkedHashMap<>();

    @Override
    public Optional<WorkflowDefinition> find(WorkflowRef ref) {
        return Optional.ofNullable(stored.get(ref));
    }

    @Override
    public List<String> versions(String name) {
        return stored.keySet().stream().filter(ref -> ref.name().equals(name)).map(WorkflowRef::version).toList();
    }

    @Override
    public void add(List<WorkflowDefinition> definitions) {
        for (var definition : definitions) {
            if (stored.putIfAbsent(definition.ref(), definition) != null) {
                throw new IllegalStateException(definition.ref() + " is already stored");
            }
        }
    }
}
