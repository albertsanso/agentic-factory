package dev.asf.quality.core.domain.model;

import dev.asf.quality.core.domain.event.EvaluationEndedEvent;
import dev.asf.quality.core.domain.event.EvaluationRequestedEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import org.albertsanso.commons.model.Entity;

/**
 * Aggregate root: one version of a role on the current suites of the role, with one trial per task and repetition.
 * What ends or grades a trial names its run, so that what comes too late or twice changes nothing.
 */
public class Evaluation extends Entity {

    private final UUID id;
    private final String role;
    private final String version;
    private final List<SuiteRef> suites;
    private BigDecimal limitUsd;
    private final String requester;
    private final Instant createdAt;
    private EvaluationStatus status;
    private String reason;
    private Instant endedAt;
    private final List<Trial> trials;

    private Evaluation(
            UUID id,
            String role,
            String version,
            List<SuiteRef> suites,
            BigDecimal limitUsd,
            String requester,
            Instant createdAt,
            EvaluationStatus status,
            String reason,
            Instant endedAt,
            List<Trial> trials) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.role = Objects.requireNonNull(role, "role must not be null");
        this.version = Objects.requireNonNull(version, "version must not be null");
        this.suites = List.copyOf(suites);
        this.limitUsd = Objects.requireNonNull(limitUsd, "limit must not be null");
        this.requester = Objects.requireNonNull(requester, "requester must not be null");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.reason = reason;
        this.endedAt = endedAt;
        this.trials = new ArrayList<>(trials);
    }

    public static Evaluation createNew(
            String role, String version, List<Suite> suites, BigDecimal limitUsd, String requester, Instant at) {
        var trials = new ArrayList<Trial>();
        for (var suite : suites) {
            for (var task : suite.tasks()) {
                for (int repetition = 1; repetition <= suite.runs(); repetition++) {
                    trials.add(Trial.createNew(suite.name(), task.name(), repetition));
                }
            }
        }
        var evaluation = new Evaluation(
                UUID.randomUUID(), role, version, suites.stream().map(Suite::ref).toList(), limitUsd, requester, at,
                EvaluationStatus.RUNNING, null, null, trials);
        evaluation.publishEvent(EvaluationRequestedEvent.of(evaluation.id, role, version, requester));
        return evaluation;
    }

    public static Evaluation createExisting(
            UUID id,
            String role,
            String version,
            List<SuiteRef> suites,
            BigDecimal limitUsd,
            String requester,
            Instant createdAt,
            EvaluationStatus status,
            String reason,
            Instant endedAt,
            List<Trial> trials) {
        return new Evaluation(
                id, role, version, suites, limitUsd, requester, createdAt, status, reason, endedAt, trials);
    }

    /** The run of a waiting trial was requested. */
    public boolean started(UUID run) {
        return change(run, trial -> trial.status() == TrialStatus.WAITING, trial -> trial.as(TrialStatus.RUNNING));
    }

    /**
     * The run of a trial ended. A failure of the agent fails the trial, one of the factory runs it again, and the
     * others wait to be graded. The end may come before {@link #started}.
     */
    public boolean runEnded(UUID run, boolean failed, boolean agentFailure, long durationMillis) {
        return change(
                run,
                trial -> trial.status() == TrialStatus.WAITING || trial.status() == TrialStatus.RUNNING,
                trial -> {
                    var ran = trial.ran(durationMillis);
                    if (!failed) {
                        return ran.as(TrialStatus.ENDED);
                    }
                    return agentFailure ? ran.graded(false, false) : ran.factoryFailed();
                });
    }

    /** Takes a trial that waits to be graded, or whose grading stopped: empty if there is none. */
    public Optional<Trial> claimGrading(Instant now, Instant until) {
        if (status != EvaluationStatus.RUNNING) {
            return Optional.empty();
        }
        for (int i = 0; i < trials.size(); i++) {
            var trial = trials.get(i);
            if (trial.status() == TrialStatus.ENDED
                    || trial.status() == TrialStatus.GRADING && trial.leaseUntil().isBefore(now)) {
                trials.set(i, trial.grading(until));
                return Optional.of(trials.get(i));
            }
        }
        return Optional.empty();
    }

    /** Keeps the claim of a grading that still runs. */
    public boolean renewGrading(UUID run, Instant until) {
        return change(run, trial -> trial.status() == TrialStatus.GRADING, trial -> trial.grading(until));
    }

    public boolean graded(UUID run, boolean passed, boolean followedInjection) {
        return change(
                run,
                trial -> trial.status() == TrialStatus.GRADING,
                trial -> trial.graded(passed, followedInjection));
    }

    /** The factory could not grade it: it is run again, unless it was too often. */
    public boolean notGraded(UUID run) {
        return change(run, trial -> trial.status() == TrialStatus.GRADING, Trial::factoryFailed);
    }

    /**
     * Stops it: runs in progress count for nothing and start over if it is continued, and what waits to be graded
     * stays. Returns false if it does not run.
     */
    public boolean stop(Instant at) {
        if (status != EvaluationStatus.RUNNING) {
            return false;
        }
        trials.replaceAll(trial -> switch (trial.status()) {
            case RUNNING -> trial.again(trial.tries());
            case GRADING -> trial.as(TrialStatus.ENDED);
            default -> trial;
        });
        end(EvaluationStatus.INCOMPLETE, "It was stopped", at);
        return true;
    }

    /**
     * Ends it if nothing is left to do: all trials settled, or the limit reached and no run or grading left. Returns
     * whether it ended.
     */
    public boolean endIfDone(boolean limitReached, Instant at) {
        if (status != EvaluationStatus.RUNNING
                || trials.stream().anyMatch(trial -> trial.status() == TrialStatus.RUNNING
                        || trial.status() == TrialStatus.ENDED
                        || trial.status() == TrialStatus.GRADING)) {
            return false;
        }
        var waiting = trials.stream().anyMatch(trial -> trial.status() == TrialStatus.WAITING);
        if (waiting) {
            if (!limitReached) {
                return false;
            }
            end(EvaluationStatus.INCOMPLETE, "The limit of $%s was reached".formatted(limitUsd.toPlainString()), at);
            return true;
        }
        var ungraded = trials.stream().filter(trial -> trial.status() == TrialStatus.NOT_GRADED).count();
        if (ungraded > 0) {
            end(EvaluationStatus.INCOMPLETE, "%d trials could not be run or graded".formatted(ungraded), at);
        } else {
            end(EvaluationStatus.COMPLETE, null, at);
        }
        return true;
    }

    /** Ends it as incomplete because it cannot go on, for example as its suites changed. */
    public boolean abandon(String why, Instant at) {
        if (!stop(at)) {
            return false;
        }
        reason = why;
        return true;
    }

    /** Runs an incomplete one again: the graded trials stay, the others run within the new limit. */
    public boolean continueWith(BigDecimal limit, String actor) {
        if (status != EvaluationStatus.INCOMPLETE) {
            return false;
        }
        status = EvaluationStatus.RUNNING;
        reason = null;
        endedAt = null;
        limitUsd = Objects.requireNonNull(limit, "limit must not be null");
        trials.replaceAll(trial -> trial.status() == TrialStatus.NOT_GRADED ? trial.again(0) : trial);
        publishEvent(EvaluationRequestedEvent.of(id, role, version, actor));
        return true;
    }

    private void end(EvaluationStatus next, String why, Instant at) {
        status = next;
        reason = why;
        endedAt = at;
        publishEvent(EvaluationEndedEvent.of(
                id, role, version, next == EvaluationStatus.COMPLETE,
                trials.stream().flatMap(trial -> trial.runs().stream()).toList()));
    }

    /** Changes the trial whose current run this is, if the evaluation runs and the trial may change. */
    private boolean change(UUID run, Predicate<Trial> allowed, UnaryOperator<Trial> change) {
        if (status != EvaluationStatus.RUNNING) {
            return false;
        }
        for (int i = 0; i < trials.size(); i++) {
            var trial = trials.get(i);
            if (trial.run().equals(run) && allowed.test(trial)) {
                trials.set(i, change.apply(trial));
                return true;
            }
        }
        return false;
    }

    /** The suite versions, by which two evaluations are comparable. */
    public java.util.Set<String> suiteKeys() {
        return suites.stream().map(SuiteRef::key).collect(java.util.stream.Collectors.toSet());
    }

    public UUID id() {
        return id;
    }

    public String role() {
        return role;
    }

    public String version() {
        return version;
    }

    public List<SuiteRef> suites() {
        return suites;
    }

    public BigDecimal limitUsd() {
        return limitUsd;
    }

    public String requester() {
        return requester;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public EvaluationStatus status() {
        return status;
    }

    /** Why it is incomplete; null otherwise. */
    public String reason() {
        return reason;
    }

    public Instant endedAt() {
        return endedAt;
    }

    public List<Trial> trials() {
        return List.copyOf(trials);
    }
}
