package dev.asf.projectworkflow.core;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/**
 * The definitions that the files of this process declare, all of them valid. New work starts with the
 * highest version of the configured workflow among them.
 */
public class WorkflowCatalogue {

    private final List<WorkflowDefinition> definitions;
    private final WorkflowRef current;

    /**
     * @param roles the configured agent roles
     * @param workflow the name of the workflow that new work follows
     * @param source where the files were read from, for the message if that workflow is not among them
     */
    public WorkflowCatalogue(List<DeclaredWorkflow> declared, Set<String> roles, String workflow, String source) {
        var files = new LinkedHashMap<WorkflowRef, String>();
        this.definitions = declared.stream()
                .map(file -> {
                    var definition = definition(file, roles);
                    var other = files.put(definition.ref(), file.file());
                    if (other != null) {
                        throw new InvalidWorkflowException(
                                "%s and %s both define %s".formatted(other, file.file(), definition.ref()));
                    }
                    return definition;
                })
                .toList();
        this.current = definitions.stream()
                .filter(definition -> definition.ref().name().equals(workflow))
                .max(WorkflowDefinition::compareVersion)
                .orElseThrow(() -> new InvalidWorkflowException(
                        "No file in %s defines the workflow '%s'".formatted(source, workflow)))
                .ref();
    }

    public List<WorkflowDefinition> definitions() {
        return definitions;
    }

    public WorkflowRef current() {
        return current;
    }

    private static WorkflowDefinition definition(DeclaredWorkflow declared, Set<String> roles) {
        WorkflowDefinition definition;
        try {
            definition = new WorkflowDefinition(
                    new WorkflowRef(declared.name(), declared.version()), declared.stages());
        } catch (IllegalArgumentException e) {
            throw new InvalidWorkflowException(declared.file() + ": " + e.getMessage(), e);
        }
        for (var stage : definition.stages()) {
            if (!roles.contains(stage.agentRole())) {
                throw new InvalidWorkflowException("%s: Stage '%s' names the unknown agent role '%s'"
                        .formatted(declared.file(), stage.id(), stage.agentRole()));
            }
        }
        return definition;
    }
}
