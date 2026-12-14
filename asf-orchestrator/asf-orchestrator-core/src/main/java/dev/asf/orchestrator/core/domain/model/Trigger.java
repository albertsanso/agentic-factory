package dev.asf.orchestrator.core.domain.model;

/** What happened to a work item since the orchestrator last acted on it. */
public sealed interface Trigger {

    record Started() implements Trigger {}

    /** A person asked for this stage to run: by a retry, an answer or a resume. */
    record StageRequested(String stage) implements Trigger {}

    record StageSucceeded(String stage) implements Trigger {}

    record StageFailed(String stage, String reason) implements Trigger {}

    /** The stage found the work wrong; {@code roundsUsed} counts the returns that the work item already had. */
    record DefectsFound(String stage, String findings, int roundsUsed) implements Trigger {}
}
