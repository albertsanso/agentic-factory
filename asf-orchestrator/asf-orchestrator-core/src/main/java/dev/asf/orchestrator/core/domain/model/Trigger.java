package dev.asf.orchestrator.core.domain.model;

import dev.asf.platform.kernel.RiskTier;

/** What happened to a work item since the orchestrator last acted on it. */
public sealed interface Trigger {

    record Started() implements Trigger {}

    /** A person asked for this stage to run: by a retry, an answer or a resume. */
    record StageRequested(String stage) implements Trigger {}

    /** {@code tier} is that of the change after the stage. */
    record StageSucceeded(String stage, RiskTier tier) implements Trigger {}

    /** The gate after {@code stage} was approved, or a person asked for changes there. */
    record GateDecided(String stage, boolean approved) implements Trigger {}

    record StageFailed(String stage, String reason) implements Trigger {}

    /** The stage found the work wrong; {@code roundsUsed} counts the returns that the work item already had. */
    record DefectsFound(String stage, String findings, int roundsUsed) implements Trigger {}
}
