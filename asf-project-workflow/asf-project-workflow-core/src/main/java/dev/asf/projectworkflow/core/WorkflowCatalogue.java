package dev.asf.projectworkflow.core;

import dev.asf.platform.kernel.QualityCheck;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkKind;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * The definitions that the files of this process declare, all of them valid. New work starts with the
 * highest version among them of the workflow that is configured for its kind.
 */
public class WorkflowCatalogue {

    private final List<WorkflowDefinition> definitions;
    private final Map<WorkflowRef, WorkflowDescription> descriptions = new HashMap<>();
    private final Map<WorkKind, WorkflowRef> current = new EnumMap<>(WorkKind.class);

    /**
     * @param roles the configured agent roles
     * @param workflows the name of the workflow of each kind of work; only that of intents must have a file
     * @param source where the files were read from, for the message if that of intents is not among them
     */
    public WorkflowCatalogue(
            List<DeclaredWorkflow> declared,
            AgentRoles roles,
            Map<WorkKind, String> workflows,
            String source) {
        var files = new LinkedHashMap<WorkflowRef, String>();
        this.definitions = declared.stream()
                .map(file -> {
                    var definition = definition(file, roles);
                    if (file.description() != null) {
                        descriptions.put(definition.ref(), file.description());
                    }
                    var other = files.put(definition.ref(), file.file());
                    if (other != null) {
                        throw new InvalidWorkflowException(
                                "%s and %s both define %s".formatted(other, file.file(), definition.ref()));
                    }
                    return definition;
                })
                .toList();
        for (var kind : WorkKind.values()) {
            var name = workflows.get(kind);
            highest(name).ifPresent(definition -> {
                current.put(kind, resulting(definition, kind));
                if (kind == WorkKind.TESTS) {
                    heldToTestCode(definition, roles.keeping());
                }
            });
            if (kind == WorkKind.INTENT && !current.containsKey(kind)) {
                throw new InvalidWorkflowException("No file in %s defines the workflow '%s'".formatted(source, name));
            }
        }
    }

    public List<WorkflowDefinition> definitions() {
        return definitions;
    }

    /** The version that work of this kind starts with; empty if no file defines the workflow for it. */
    public Optional<WorkflowRef> current(WorkKind kind) {
        return Optional.ofNullable(current.get(kind));
    }

    /** Empty if no file defines this version, also if it was published once. */
    public Optional<WorkflowDefinition> declared(WorkflowRef ref) {
        return definitions.stream().filter(definition -> definition.ref().equals(ref)).findFirst();
    }

    /** What the file of this version says to people; empty if it says nothing. */
    public Optional<WorkflowDescription> description(WorkflowRef ref) {
        return Optional.ofNullable(descriptions.get(ref));
    }

    /** The highest version of the same workflow, if it is a higher one than this. */
    public Optional<WorkflowRef> newer(WorkflowDefinition definition) {
        return highest(definition.ref().name())
                .filter(highest -> highest.compareVersion(definition) > 0)
                .map(WorkflowDefinition::ref);
    }

    private Optional<WorkflowDefinition> highest(String workflow) {
        return definitions.stream()
                .filter(definition -> definition.ref().name().equals(workflow))
                .max(WorkflowDefinition::compareVersion);
    }

    private static WorkflowRef resulting(WorkflowDefinition definition, WorkKind kind) {
        if (definition.result() != kind.result()) {
            throw new InvalidWorkflowException(
                    "The workflow '%s' that %s names for %s results in a %s, not in a %s"
                            .formatted(definition.ref().name(), kind.setting(), kind.text(),
                                    definition.result().text(), kind.result().text()));
        }
        return definition.ref();
    }

    /** Work for tests must not deliver what was not held to test code, so no agent may change it afterwards. */
    private static void heldToTestCode(WorkflowDefinition definition, Set<String> keeping) {
        var stages = definition.stages();
        var check = QualityCheck.TEST_ONLY.label();
        var refused = "The workflow '%s' that %s names for %s "
                .formatted(definition.ref().name(), WorkKind.TESTS.setting(), WorkKind.TESTS.text());
        var checked = IntStream.range(0, stages.size())
                .filter(i -> stages.get(i).exit() != null && stages.get(i).exit().checks().contains(check))
                .max()
                .orElseThrow(() -> new InvalidWorkflowException(
                        refused + "cannot be used: no stage of it requires the check '%s'".formatted(check)));
        for (var stage : stages.subList(checked + 1, stages.size())) {
            if (keeping.contains(stage.agentRole())) {
                throw new InvalidWorkflowException(refused
                        + "cannot be used: the agent '%s' of stage '%s' keeps its changes, after the check '%s'"
                                .formatted(stage.agentRole(), stage.id(), check));
            }
        }
    }

    private static WorkflowDefinition definition(DeclaredWorkflow declared, AgentRoles roles) {
        var result = declared.result() == null
                ? WorkflowResult.CHANGE
                : WorkflowResult.of(declared.result())
                        .orElseThrow(() -> new InvalidWorkflowException("%s: 'result' must be change or review, not '%s'"
                                .formatted(declared.file(), declared.result())));
        WorkflowDefinition definition;
        try {
            definition = new WorkflowDefinition(
                    new WorkflowRef(declared.name(), declared.version()), declared.stages(), result, declared.feedbackTo(),
                    declared.iterations());
        } catch (IllegalArgumentException e) {
            throw new InvalidWorkflowException(declared.file() + ": " + e.getMessage(), e);
        }
        for (var stage : definition.stages()) {
            if (!roles.all().contains(stage.agentRole())) {
                throw new InvalidWorkflowException("%s: Stage '%s' names the unknown agent role '%s'"
                        .formatted(declared.file(), stage.id(), stage.agentRole()));
            }
            if (result == WorkflowResult.REVIEW && roles.keeping().contains(stage.agentRole())) {
                throw new InvalidWorkflowException(("%s: Stage '%s': the agent '%s' keeps its changes, which no agent "
                                + "of a review may").formatted(declared.file(), stage.id(), stage.agentRole()));
            }
            specification(declared.file(), definition, stage, roles);
        }
        plan(declared.file(), definition, roles);
        return definition;
    }

    /**
     * A plan is written once and carried out by the stage right after it. There is no change yet that anybody could judge,
     * so nothing decides or checks after the plan.
     */
    private static void plan(String file, WorkflowDefinition definition, AgentRoles roles) {
        var stages = definition.stages();
        String planning = null;
        for (int i = 0; i < stages.size(); i++) {
            var stage = stages.get(i);
            var where = "%s: Stage '%s'".formatted(file, stage.id());
            if (roles.sometimesPlanning().contains(stage.agentRole())) {
                throw new InvalidWorkflowException("%s: all versions of the agent '%s' must write a plan, or none may"
                        .formatted(where, stage.agentRole()));
            }
            var plans = roles.planning().contains(stage.agentRole());
            if (stage.tasks() != null) {
                if (plans || !roles.planning().contains(stages.get(i - 1).agentRole())) {
                    throw new InvalidWorkflowException("%s: 'tasks' needs a plan, and the stage before it writes none"
                            .formatted(where));
                }
                if (!roles.keeping().contains(stage.agentRole())) {
                    throw new InvalidWorkflowException(
                            "%s: the changes of the agent '%s' are discarded, so it cannot carry out tasks"
                                    .formatted(where, stage.agentRole()));
                }
            }
            if (!plans) {
                continue;
            }
            if (planning != null) {
                throw new InvalidWorkflowException("%s: only one stage can write a plan, and '%s' does already"
                        .formatted(where, planning));
            }
            planning = stage.id();
            if (i + 1 == stages.size() || stages.get(i + 1).tasks() == null) {
                throw new InvalidWorkflowException(
                        "%s: the agent '%s' writes a plan, so the next stage must have 'tasks'"
                                .formatted(where, stage.agentRole()));
            }
            if (stage.gate() != null || stage.exit() != null) {
                throw new InvalidWorkflowException("%s: a stage that writes a plan cannot have '%s', as there is no "
                        .formatted(where, stage.gate() != null ? "gate" : "exit") + "change yet");
            }
        }
    }

    /**
     * A specification comes first, and its requester decides about it. Nothing else is theirs to decide: whether a
     * gate is about one follows from what the agent writes, so it is checked here, where the agents are known.
     */
    private static void specification(
            String file, WorkflowDefinition definition, Stage stage, AgentRoles roles) {
        var where = "%s: Stage '%s'".formatted(file, stage.id());
        if (roles.ambiguous().contains(stage.agentRole())) {
            throw new InvalidWorkflowException(("%s: all versions of the agent '%s' must write a specification and have "
                            + "'changes: discard', or none may write one").formatted(where, stage.agentRole()));
        }
        var decidedByRequester = stage.gate() != null && stage.gate().asksRequester();
        if (!roles.specifying().contains(stage.agentRole())) {
            if (decidedByRequester) {
                throw new InvalidWorkflowException(("%s: only a specification can have the approver '%s', and the agent "
                                + "'%s' writes none").formatted(where, Gate.REQUESTER, stage.agentRole()));
            }
            return;
        }
        if (!definition.stages().getFirst().equals(stage)) {
            throw new InvalidWorkflowException("%s: the agent '%s' writes a specification, so its stage must be the first"
                    .formatted(where, stage.agentRole()));
        }
        if (!decidedByRequester) {
            throw new InvalidWorkflowException(("%s: the agent '%s' writes a specification, so the stage needs a gate "
                            + "with '%s: 0' as its only approver").formatted(where, stage.agentRole(), Gate.REQUESTER));
        }
    }
}
