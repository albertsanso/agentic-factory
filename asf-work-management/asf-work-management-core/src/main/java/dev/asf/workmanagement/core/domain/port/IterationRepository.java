package dev.asf.workmanagement.core.domain.port;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.IterationReport;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.Proposal;
import dev.asf.workmanagement.core.domain.model.ScopeChange;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Every write also publishes the events that the iteration recorded. Write only in {@link PlanningTransactions}. */
public interface IterationRepository {

    /** Each project counts for itself. */
    int nextIteration(String project);

    void save(Iteration iteration);

    Optional<Iteration> findIteration(String project, int number);

    void save(ScopeChange change);

    /** Those of an iteration, oldest first. */
    List<ScopeChange> changes(String project, int iteration);

    /** Those of every project that wait for a decision and whose iteration is active. */
    List<ScopeChange> submittedChanges();

    void save(Proposal proposal);

    Optional<Proposal> findProposal(WorkItemId id);

    /** Those of an iteration, newest first. */
    List<Proposal> proposals(String project, int iteration);

    /** What the iteration came to, stored with its closing and never again. */
    void saveReport(String project, int number, IterationReport report);

    /** Empty before the iteration is closed. */
    Optional<IterationReport> findReport(String project, int number);

    /** Newest first. */
    List<Iteration> iterations(String project);

    /** Those of every project whose scope waits for a decision. */
    List<Iteration> submitted();

    /** The active ones of every project, the first to end first. */
    List<Iteration> active();

    /** The active ones of every project whose time was over at {@code now}. */
    List<Iteration> overdue(Instant now);

    /** The one that is planned or submitted. */
    default Optional<Iteration> planned(String project) {
        return iterations(project).stream().filter(Iteration::plannable).findFirst();
    }

    /** The one that is active or in review. */
    default Optional<Iteration> running(String project) {
        return iterations(project).stream().filter(Iteration::running).findFirst();
    }
}
