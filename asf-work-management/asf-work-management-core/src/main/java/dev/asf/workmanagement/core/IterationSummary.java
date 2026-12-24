package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.IterationStatus;
import java.time.Instant;

/** An iteration in a list. The times are null until they are known. */
public record IterationSummary(
        String project,
        int number,
        String goal,
        IterationStatus status,
        int requirements,
        Instant startedAt,
        Instant endsAt,
        Instant closedAt) {

    public static IterationSummary of(Iteration iteration) {
        return new IterationSummary(
                iteration.project(),
                iteration.number(),
                iteration.goal(),
                iteration.status(),
                iteration.commitments().size(),
                iteration.startedAt(),
                iteration.endsAt(),
                iteration.closedAt());
    }
}
