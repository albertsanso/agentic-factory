package dev.asf.projectworkflow.core;

import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import java.util.Optional;

/**
 * The rules about a definition that depend on the configured agents, for definition files and for drafts alike. What a
 * definition alone shows is checked by its constructor.
 */
public class WorkflowDefinitionCheck {

    private final AgentRoles roles;

    public WorkflowDefinitionCheck(AgentRoles roles) {
        this.roles = roles;
    }

    /** The first thing that is wrong, or empty. */
    public Optional<WorkflowProblem> problem(WorkflowDefinition definition) {
        try {
            for (var stage : definition.stages()) {
                if (!roles.all().contains(stage.agentRole())) {
                    throw invalid(stage, "Stage '%s' names the unknown agent role '%s'"
                            .formatted(stage.id(), stage.agentRole()));
                }
                if (definition.result() != WorkflowResult.CHANGE && roles.keeping().contains(stage.agentRole())) {
                    throw invalid(stage, ("Stage '%s': the agent '%s' keeps its changes, which no agent "
                            + "of a %s may").formatted(stage.id(), stage.agentRole(), definition.result().text()));
                }
                if (definition.result() == WorkflowResult.DIAGNOSIS && !roles.diagnosing().contains(stage.agentRole())) {
                    throw invalid(stage, "Stage '%s': the agent '%s' writes no diagnosis"
                            .formatted(stage.id(), stage.agentRole()));
                }
                if (definition.result() == WorkflowResult.INCIDENT && !roles.investigating().contains(stage.agentRole())) {
                    throw invalid(stage, "Stage '%s': the agent '%s' writes no incident report"
                            .formatted(stage.id(), stage.agentRole()));
                }
                specification(definition, stage);
            }
            plan(definition);
        } catch (Invalid e) {
            return Optional.of(e.problem);
        }
        return Optional.empty();
    }

    /**
     * A plan is written once and carried out by the stage right after it. There is no change yet that anybody could judge,
     * so nothing decides or checks after the plan.
     */
    private void plan(WorkflowDefinition definition) {
        var stages = definition.stages();
        String planning = null;
        for (int i = 0; i < stages.size(); i++) {
            var stage = stages.get(i);
            var where = "Stage '%s'".formatted(stage.id());
            if (roles.sometimesPlanning().contains(stage.agentRole())) {
                throw invalid(stage, "%s: all versions of the agent '%s' must write a plan, or none may"
                        .formatted(where, stage.agentRole()));
            }
            var plans = roles.planning().contains(stage.agentRole());
            if (stage.tasks() != null) {
                if (plans || !roles.planning().contains(stages.get(i - 1).agentRole())) {
                    throw invalid(stage, "%s: 'tasks' needs a plan, and the stage before it writes none"
                            .formatted(where));
                }
                if (!roles.keeping().contains(stage.agentRole())) {
                    throw invalid(stage, 
                            "%s: the changes of the agent '%s' are discarded, so it cannot carry out tasks"
                                    .formatted(where, stage.agentRole()));
                }
            }
            if (!plans) {
                continue;
            }
            if (planning != null) {
                throw invalid(stage, "%s: only one stage can write a plan, and '%s' does already"
                        .formatted(where, planning));
            }
            planning = stage.id();
            if (i + 1 == stages.size() || stages.get(i + 1).tasks() == null) {
                throw invalid(stage, 
                        "%s: the agent '%s' writes a plan, so the next stage must have 'tasks'"
                                .formatted(where, stage.agentRole()));
            }
            if (stage.gate() != null || stage.exit() != null) {
                throw invalid(stage, "%s: a stage that writes a plan cannot have '%s', as there is no "
                        .formatted(where, stage.gate() != null ? "gate" : "exit") + "change yet");
            }
        }
    }

    /**
     * A specification comes first, and its requester decides about it. Nothing else is theirs to decide: whether a
     * gate is about one follows from what the agent writes, so it is checked here, where the agents are known.
     */
    private void specification(WorkflowDefinition definition, Stage stage) {
        var where = "Stage '%s'".formatted(stage.id());
        if (roles.ambiguous().contains(stage.agentRole())) {
            throw invalid(stage, ("%s: all versions of the agent '%s' must write a specification and have "
                            + "'changes: discard', or none may write one").formatted(where, stage.agentRole()));
        }
        var decidedByRequester = stage.gate() != null && stage.gate().asksRequester();
        if (!roles.specifying().contains(stage.agentRole())) {
            if (decidedByRequester) {
                throw invalid(stage, ("%s: only a specification can have the approver '%s', and the agent "
                                + "'%s' writes none").formatted(where, Gate.REQUESTER, stage.agentRole()));
            }
            return;
        }
        if (!definition.stages().getFirst().equals(stage)) {
            throw invalid(stage, "%s: the agent '%s' writes a specification, so its stage must be the first"
                    .formatted(where, stage.agentRole()));
        }
        if (!decidedByRequester) {
            throw invalid(stage, ("%s: the agent '%s' writes a specification, so the stage needs a gate "
                            + "with '%s: 0' as its only approver").formatted(where, stage.agentRole(), Gate.REQUESTER));
        }
    }

    private static Invalid invalid(Stage stage, String message) {
        return new Invalid(new WorkflowProblem(stage.id(), message));
    }

    private static final class Invalid extends RuntimeException {

        private final transient WorkflowProblem problem;

        private Invalid(WorkflowProblem problem) {
            super(problem.message(), null, false, false);
            this.problem = problem;
        }
    }
}
