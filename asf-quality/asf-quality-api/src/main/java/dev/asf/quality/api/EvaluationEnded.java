package dev.asf.quality.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.List;
import java.util.UUID;

/** An evaluation is complete, or incomplete. {@code runs} are the runs of its trials, those cancelled too. */
public record EvaluationEnded(UUID evaluationId, String role, String version, boolean complete, List<UUID> runs)
        implements DomainEvent {}
