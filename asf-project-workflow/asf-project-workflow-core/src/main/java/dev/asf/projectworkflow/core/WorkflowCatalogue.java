package dev.asf.projectworkflow.core;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The definitions that the files of this process declare, all of them valid. New work starts with the
 * highest version among them of the workflow that is configured for its kind: one for intents, one for reviews
 * of pull requests.
 */
public class WorkflowCatalogue {

    private final List<WorkflowDefinition> definitions;
    private final WorkflowRef current;
    private final WorkflowRef currentReview;

    /**
     * @param roles the configured agent roles
     * @param keeping the roles whose changes are collected, so that they cannot review
     * @param workflow the name of the workflow that intents follow
     * @param reviewWorkflow the name of the workflow that reviews follow; it may have no file
     * @param source where the files were read from, for the message if that workflow is not among them
     */
    public WorkflowCatalogue(
            List<DeclaredWorkflow> declared,
            Set<String> roles,
            Set<String> keeping,
            String workflow,
            String reviewWorkflow,
            String source) {
        var files = new LinkedHashMap<WorkflowRef, String>();
        this.definitions = declared.stream()
                .map(file -> {
                    var definition = definition(file, roles, keeping);
                    var other = files.put(definition.ref(), file.file());
                    if (other != null) {
                        throw new InvalidWorkflowException(
                                "%s and %s both define %s".formatted(other, file.file(), definition.ref()));
                    }
                    return definition;
                })
                .toList();
        this.current = highest(workflow)
                .map(definition -> resulting(
                        definition, WorkflowResult.CHANGE, "intents", "asf.workflow (ASF_WORKFLOW)"))
                .orElseThrow(() -> new InvalidWorkflowException(
                        "No file in %s defines the workflow '%s'".formatted(source, workflow)));
        this.currentReview = highest(reviewWorkflow)
                .map(definition -> resulting(definition, WorkflowResult.REVIEW, "reviews",
                        "asf.review-workflow (ASF_REVIEW_WORKFLOW)"))
                .orElse(null);
    }

    public List<WorkflowDefinition> definitions() {
        return definitions;
    }

    /** The version that intents start with. */
    public WorkflowRef current() {
        return current;
    }

    /** The version that reviews start with; empty if no file defines the workflow for them. */
    public Optional<WorkflowRef> currentReview() {
        return Optional.ofNullable(currentReview);
    }

    private Optional<WorkflowDefinition> highest(String workflow) {
        return definitions.stream()
                .filter(definition -> definition.ref().name().equals(workflow))
                .max(WorkflowDefinition::compareVersion);
    }

    private static WorkflowRef resulting(
            WorkflowDefinition definition, WorkflowResult result, String kind, String setting) {
        if (definition.result() != result) {
            throw new InvalidWorkflowException(
                    "The workflow '%s' that %s names for %s results in a %s, not in a %s"
                            .formatted(definition.ref().name(), setting, kind, definition.result().text(),
                                    result.text()));
        }
        return definition.ref();
    }

    private static WorkflowDefinition definition(DeclaredWorkflow declared, Set<String> roles, Set<String> keeping) {
        var result = declared.result() == null
                ? WorkflowResult.CHANGE
                : WorkflowResult.of(declared.result())
                        .orElseThrow(() -> new InvalidWorkflowException("%s: 'result' must be change or review, not '%s'"
                                .formatted(declared.file(), declared.result())));
        WorkflowDefinition definition;
        try {
            definition = new WorkflowDefinition(
                    new WorkflowRef(declared.name(), declared.version()), declared.stages(), result);
        } catch (IllegalArgumentException e) {
            throw new InvalidWorkflowException(declared.file() + ": " + e.getMessage(), e);
        }
        for (var stage : definition.stages()) {
            if (!roles.contains(stage.agentRole())) {
                throw new InvalidWorkflowException("%s: Stage '%s' names the unknown agent role '%s'"
                        .formatted(declared.file(), stage.id(), stage.agentRole()));
            }
            if (result == WorkflowResult.REVIEW && keeping.contains(stage.agentRole())) {
                throw new InvalidWorkflowException(("%s: Stage '%s': the agent '%s' keeps its changes, which no agent "
                                + "of a review may").formatted(declared.file(), stage.id(), stage.agentRole()));
            }
        }
        return definition;
    }
}
