package dev.asf.quality.core;

import dev.asf.platform.kernel.RunId;
import dev.asf.quality.core.domain.model.Criterion;
import dev.asf.quality.core.domain.model.Finding;
import dev.asf.quality.core.domain.model.VerificationStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One verification with its result. Accepted findings carry their acceptance, also if it came after the check.
 */
public record VerificationDetails(
        UUID id,
        RunId runId,
        String stage,
        VerificationStatus status,
        Instant requestedAt,
        Instant finishedAt,
        String reason,
        List<Criterion> criteria,
        List<Finding> findings,
        String vulnerabilityData) {}
