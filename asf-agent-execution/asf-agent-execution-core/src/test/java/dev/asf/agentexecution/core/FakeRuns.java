package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.RiskClaim;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Holds one run, which is found by its token. */
public class FakeRuns implements RunRepository {

    public Run run;

    public FakeRuns(Run run) {
        this.run = run;
    }

    @Override
    public void insertIfAbsent(Run run) {}

    @Override
    public Optional<Run> find(RunId id) {
        return Optional.of(run);
    }

    @Override
    public Optional<Run> findByTokenHash(String tokenHash) {
        return tokenHash.equals(run.tokenHash()) ? Optional.of(run) : Optional.empty();
    }

    @Override
    public boolean update(RunId id, Predicate<Run> change) {
        return change.test(run);
    }

    @Override
    public Optional<Run> updateNextClaimable(Instant now, int maxAttempts, Consumer<Run> change) {
        return Optional.empty();
    }

    @Override
    public void updateExhausted(Instant now, int maxAttempts, Consumer<Run> change) {}

    @Override
    public void updateUnfinished(WorkItemId workItemId, Consumer<Run> change) {}

    @Override
    public Optional<RiskClaim> highestRiskClaim(WorkItemId workItemId) {
        return Optional.empty();
    }

    @Override
    public void importChange(WorkItemId workItemId, UUID importId, RunChanges changes) {}
}
