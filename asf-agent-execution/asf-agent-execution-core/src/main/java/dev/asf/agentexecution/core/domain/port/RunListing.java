package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.RunFilter;
import dev.asf.agentexecution.core.RunSummary;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Finds runs over all work, by request time and then ID, newest first. */
public interface RunListing {

    /** Up to {@code limit} runs that come after {@code after} in that order, or from the newest if it is null. */
    List<RunSummary> find(RunFilter filter, Position after, int limit);

    record Position(Instant requestedAt, UUID runId) {}
}
