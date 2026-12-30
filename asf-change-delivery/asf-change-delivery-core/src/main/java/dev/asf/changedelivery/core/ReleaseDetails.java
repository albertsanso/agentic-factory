package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.model.Statement;
import java.time.Instant;
import java.util.List;

/**
 * A release as people see it. {@code ranges} are the repositories that it holds or has still to read, and
 * {@code leftOut} those of the project that are no part of it: without pull requests, or with nothing new.
 */
public record ReleaseDetails(
        String project,
        int number,
        String version,
        ReleaseState state,
        int revision,
        String createdBy,
        Instant createdAt,
        boolean reading,
        String notes,
        List<ReleaseRange> ranges,
        List<String> leftOut,
        List<Statement> statements) {}
