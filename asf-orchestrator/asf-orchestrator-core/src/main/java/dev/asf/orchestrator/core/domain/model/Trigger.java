package dev.asf.orchestrator.core.domain.model;

/** What happened to a work item since the orchestrator last acted on it. */
public sealed interface Trigger {

    record Started() implements Trigger {}

    record StageSucceeded(String stage) implements Trigger {}

    record StageFailed(String stage, String reason) implements Trigger {}
}
