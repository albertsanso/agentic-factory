package dev.asf.projectworkflow.api;

import dev.asf.platform.kernel.WorkflowRef;
import java.util.HashSet;
import java.util.List;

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

    /** {@code rework} is null if the stage has nothing to return to when it finds defects. */
    public record Stage(String id, String agentRole, Rework rework) {

        public Stage(String id, String agentRole) {
            this(id, agentRole, null);
        }
    }

    /** Where defects lead: back to {@code stage}, at most {@code maxRounds} times. */
    public record Rework(String stage, int maxRounds) {}
}
