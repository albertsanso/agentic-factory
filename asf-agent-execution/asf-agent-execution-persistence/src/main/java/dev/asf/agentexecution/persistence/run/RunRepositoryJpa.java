package dev.asf.agentexecution.persistence.run;

import dev.asf.agentexecution.api.DefectsFound;
import dev.asf.agentexecution.api.RunCompleted;
import dev.asf.agentexecution.api.RunFailed;
import dev.asf.agentexecution.api.RunStarted;
import dev.asf.agentexecution.api.FailureCause;
import dev.asf.agentexecution.api.TranscriptRead;
import dev.asf.agentexecution.api.TrialEnded;
import dev.asf.agentexecution.core.domain.event.AttemptEndedEvent;
import dev.asf.agentexecution.core.domain.event.DefectsFoundEvent;
import dev.asf.agentexecution.api.ProposalEnded;
import dev.asf.agentexecution.core.domain.event.ProposalEndedEvent;
import dev.asf.agentexecution.core.domain.event.RunCompletedEvent;
import dev.asf.agentexecution.core.domain.event.RunFailedEvent;
import dev.asf.agentexecution.core.domain.event.RunStartedEvent;
import dev.asf.agentexecution.core.domain.event.TranscriptReadEvent;
import dev.asf.agentexecution.core.domain.event.TrialEndedEvent;
import dev.asf.agentexecution.core.domain.model.RiskClaim;
import dev.asf.agentexecution.core.domain.model.Run;
import dev.asf.agentexecution.core.domain.model.RunStatus;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.agentexecution.persistence.sandboxremoval.SandboxRemovalRepositoryJdbc;
import dev.asf.platform.messaging.Outbox;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.albertsanso.commons.event.Event;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class RunRepositoryJpa implements RunRepository {

    private final RunRepositoryHelper helper;
    private final RunJPAToRunMapper toDomain;
    private final RunToRunJPAMapper toJpa;
    private final Outbox outbox;
    private final JdbcClient jdbc;

    RunRepositoryJpa(
            RunRepositoryHelper helper, RunJPAToRunMapper toDomain, RunToRunJPAMapper toJpa, Outbox outbox,
            JdbcClient jdbc) {
        this.helper = helper;
        this.toDomain = toDomain;
        this.toJpa = toJpa;
        this.outbox = outbox;
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void insertIfAbsent(Run run) {
        var task = run.task();
        var start = task.start();
        helper.insertIfAbsent(
                run.id().value(),
                task.workItemId().value(),
                task.stage(),
                task.agentRole(),
                run.agentVersion().toString(),
                task.repository(),
                task.instructions(),
                run.status().name(),
                run.trial(),
                run.purpose().name(),
                task.planTask(),
                start == null ? null : start.baseCommit(),
                start == null ? null : start.changeSet(),
                start == null ? null : start.sha256(),
                start == null ? null : start.merge());
    }

    @Override
    public Optional<Run> find(RunId id) {
        return helper.findById(id.value()).map(toDomain);
    }

    @Override
    public Optional<Run> findByTokenHash(String tokenHash) {
        return helper.findByTokenHash(tokenHash).map(toDomain);
    }

    @Override
    @Transactional
    public boolean update(RunId id, Predicate<Run> change) {
        var run = helper.findByIdForUpdate(id.value()).map(toDomain);
        if (run.isEmpty() || !change.test(run.get())) {
            return false;
        }
        save(run.get());
        return true;
    }

    @Override
    @Transactional
    public Optional<Run> updateNextClaimable(Instant now, int maxAttempts, Consumer<Run> change) {
        var run = helper.findNextClaimableForUpdate(now, maxAttempts).map(toDomain);
        run.ifPresent(change.andThen(this::save));
        return run;
    }

    @Override
    @Transactional
    public void updateExhausted(Instant now, int maxAttempts, Consumer<Run> change) {
        helper.findExhaustedForUpdate(now, maxAttempts).stream()
                .map(toDomain)
                .forEach(change.andThen(this::save));
    }

    @Override
    @Transactional
    public void updateUnfinished(WorkItemId workItemId, Consumer<Run> change) {
        helper.findUnfinishedForUpdate(workItemId.value()).stream()
                .map(toDomain)
                .forEach(change.andThen(this::save));
    }

    @Override
    public Optional<RiskClaim> highestRiskClaim(WorkItemId workItemId) {
        return helper.findFirstByWorkItemIdAndStatusInAndRiskTierNotNullOrderByRiskTierDescRequestedAtAsc(
                        workItemId.value(), List.of(RunStatus.SUCCEEDED, RunStatus.DEFECTS_FOUND))
                .map(RunJPAToRunMapper::claim);
    }

    private void save(Run run) {
        helper.save(toJpa.apply(run));
        for (var event : run.getEvents()) {
            if (event instanceof AttemptEndedEvent ended) {
                // Not an event for other contexts: the sandbox of the attempt is removed, until it is gone.
                SandboxRemovalRepositoryJdbc.record(jdbc, ended.runId(), ended.attempt());
            } else {
                outbox.append(published(event));
            }
        }
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case RunStartedEvent e -> new RunStarted(
                    e.runId(), e.workItemId(), e.stage(), e.attempt(), e.agentRole(), e.agentVersion(), e.task());
            case TranscriptReadEvent e -> new TranscriptRead(e.runId(), e.workItemId(), e.actor());
            case RunCompletedEvent e -> new RunCompleted(
                    e.runId(), e.workItemId(), e.stage(), e.agentRole(), e.attempts(), e.task());
            case RunFailedEvent e -> new RunFailed(
                    e.runId(), e.workItemId(), e.stage(), e.reason(), e.agentRole(), e.attempts(), e.task());
            case DefectsFoundEvent e -> new DefectsFound(
                    e.runId(), e.workItemId(), e.stage(), e.findings(), e.agentRole(), e.attempts(), e.task());
            case TrialEndedEvent e -> new TrialEnded(
                    e.runId(),
                    e.trialId(),
                    e.outcome(),
                    e.cause() == null ? null : FailureCause.valueOf(e.cause().name()),
                    e.attempts(),
                    e.duration().toMillis());
            case ProposalEndedEvent e -> new ProposalEnded(
                    e.runId(), e.proposalId(), e.outcome(), e.reason(), e.attempts());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
