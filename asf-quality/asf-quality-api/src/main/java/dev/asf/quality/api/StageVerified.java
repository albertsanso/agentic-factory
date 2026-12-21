package dev.asf.quality.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;

/**
 * The exit criteria of a stage were checked. {@code text} holds the criteria and the findings that hold the stage,
 * or why it could not be checked.
 */
public record StageVerified(
        UUID verificationId, WorkItemId workItemId, RunId runId, String stage, Verdict verdict, String text)
        implements DomainEvent {}
