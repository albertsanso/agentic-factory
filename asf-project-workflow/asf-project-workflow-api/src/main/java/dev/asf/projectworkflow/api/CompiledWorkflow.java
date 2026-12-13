package dev.asf.projectworkflow.api;

import java.util.List;

/** A workflow definition after inheritance and validation, ready for the orchestrator to interpret. */
public record CompiledWorkflow(String name, String version, List<Stage> stages) {

    public CompiledWorkflow {
        stages = List.copyOf(stages);
        if (stages.isEmpty()) {
            throw new IllegalArgumentException("A workflow needs at least one stage");
        }
    }

    public record Stage(String id, String agentRole) {}
}
