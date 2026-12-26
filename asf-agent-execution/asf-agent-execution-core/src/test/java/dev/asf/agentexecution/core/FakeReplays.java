package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.ReplayRef;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.port.Replays;
import dev.asf.platform.kernel.RunId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class FakeReplays implements Replays {

    public final List<Run> stored = new ArrayList<>();
    public Instant requestedAt = Instant.EPOCH.plusSeconds(100);
    public RunId unfinished;

    @Override
    public Optional<RunId> insert(Run replay) {
        if (unfinished != null) {
            return Optional.of(unfinished);
        }
        stored.add(replay);
        return Optional.empty();
    }

    @Override
    public Optional<RunId> unfinishedOf(RunId repeated) {
        return Optional.ofNullable(unfinished);
    }

    @Override
    public List<ReplayRef> of(RunId repeated) {
        return List.of();
    }

    @Override
    public Instant requestedAt(RunId runId) {
        return requestedAt;
    }
}
