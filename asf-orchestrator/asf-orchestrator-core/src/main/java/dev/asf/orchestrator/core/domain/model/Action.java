package dev.asf.orchestrator.core.domain.model;

import dev.asf.projectworkflow.api.CompiledWorkflow;
import java.util.List;

/** What the orchestrator must do next. */
public sealed interface Action {

    record StartStage(CompiledWorkflow.Stage stage) implements Action {}

    /** Return to the earlier {@code stage} to correct defects. It counts as a rework round. */
    record Rework(CompiledWorkflow.Stage stage) implements Action {}

    /** Ask people with these roles to approve what {@code stage} produced. */
    record OpenGate(CompiledWorkflow.Stage stage, List<String> roles) implements Action {}

    /** {@code stage} succeeded and has exit criteria: check them before its gate and the next stage. */
    record VerifyStage(CompiledWorkflow.Stage stage) implements Action {}

    /** A person asked for changes: return to {@code stage}. It counts as no rework round. */
    record ReturnForChanges(CompiledWorkflow.Stage stage) implements Action {}

    /**
     * Feedback on the pull request: return to {@code stage}, which the workflow names for it. It counts as a round if
     * {@code countsAsRound}.
     */
    record Revise(CompiledWorkflow.Stage stage, boolean countsAsRound) implements Action {}

    record Complete() implements Action {}

    /** The last stage of a review ended: post what the agents found. */
    record PostReview() implements Action {}

    /**
     * The work needs a person. {@code roundsUsedBy} are the agent roles that took part in the rework rounds, if it is
     * blocked because these are used up, and empty for any other reason.
     */
    record Block(String reason, List<String> roundsUsedBy) implements Action {

        public Block {
            roundsUsedBy = List.copyOf(roundsUsedBy);
        }

        public Block(String reason) {
            this(reason, List.of());
        }
    }
}
