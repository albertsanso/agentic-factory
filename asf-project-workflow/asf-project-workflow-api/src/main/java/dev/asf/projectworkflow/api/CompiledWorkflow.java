package dev.asf.projectworkflow.api;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkflowRef;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** A workflow definition after inheritance and validation, ready for the orchestrator to interpret. */
public record CompiledWorkflow(String name, String version, List<Stage> stages) {

    public CompiledWorkflow {
        stages = List.copyOf(stages);
        if (stages.isEmpty()) {
            throw new IllegalArgumentException("A workflow needs at least one stage");
        }
        var ids = new HashSet<String>();
        for (int i = 0; i < stages.size(); i++) {
            if (!ids.add(stages.get(i).id())) {
                throw new IllegalArgumentException("Stage '%s' is declared twice".formatted(stages.get(i).id()));
            }
            validateRework(stages.get(i), stages.subList(0, i));
            validateGate(stages.get(i), stages.subList(0, i));
        }
    }

    public WorkflowRef ref() {
        return new WorkflowRef(name, version);
    }

    private static void validateRework(Stage stage, List<Stage> earlier) {
        var rework = stage.rework();
        if (rework == null) {
            return;
        }
        if (earlier.stream().noneMatch(candidate -> candidate.id().equals(rework.stage()))) {
            throw new IllegalArgumentException(
                    "Stage '%s' can only return to an earlier stage, not to '%s'".formatted(stage.id(), rework.stage()));
        }
        if (rework.maxRounds() < 1) {
            throw new IllegalArgumentException("Stage '%s' needs at least one rework round".formatted(stage.id()));
        }
    }

    private static void validateGate(Stage stage, List<Stage> earlier) {
        var gate = stage.gate();
        if (gate == null) {
            return;
        }
        if (gate.approvers().isEmpty()) {
            throw new IllegalArgumentException("Stage '%s': a gate needs approvers".formatted(stage.id()));
        }
        if (!stage.id().equals(gate.returnTo())
                && earlier.stream().noneMatch(candidate -> candidate.id().equals(gate.returnTo()))) {
            throw new IllegalArgumentException(
                    "Stage '%s': requested changes cannot return to '%s'".formatted(stage.id(), gate.returnTo()));
        }
    }

    /**
     * {@code rework} is null if the stage has nothing to return to when it finds defects, and {@code gate} if no
     * person decides after it.
     */
    public record Stage(String id, String agentRole, Rework rework, Gate gate) {

        public Stage(String id, String agentRole) {
            this(id, agentRole, null, null);
        }

        public Stage(String id, String agentRole, Rework rework) {
            this(id, agentRole, rework, null);
        }
    }

    /**
     * {@code approvers} holds each approver role with the lowest tier from which it is required; requested
     * changes return to {@code returnTo}.
     */
    public record Gate(String returnTo, Map<String, RiskTier> approvers) {

        public Gate {
            approvers = Map.copyOf(approvers);
        }

        /** The roles that must approve a change of this tier, in alphabetical order; empty if none. */
        public List<String> rolesAt(RiskTier tier) {
            return approvers.entrySet().stream()
                    .filter(entry -> tier.atLeast(entry.getValue()))
                    .map(Map.Entry::getKey)
                    .sorted()
                    .toList();
        }
    }

    /** Where defects lead: back to {@code stage}, at most {@code maxRounds} times. */
    public record Rework(String stage, int maxRounds) {}
}
