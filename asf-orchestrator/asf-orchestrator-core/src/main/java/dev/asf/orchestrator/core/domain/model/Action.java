package dev.asf.orchestrator.core.domain.model;

import dev.asf.projectworkflow.api.CompiledWorkflow;

/** What the orchestrator must do next. */
public sealed interface Action {

    record StartStage(CompiledWorkflow.Stage stage) implements Action {}

    /** Return to the earlier {@code stage} to correct defects. It counts as a rework round. */
    record Rework(CompiledWorkflow.Stage stage) implements Action {}

    record Complete() implements Action {}

    record Block(String reason) implements Action {}
}
