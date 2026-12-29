package dev.asf.changedelivery.core.domain.port;

import dev.asf.changedelivery.core.domain.model.BuildDiagnosis;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/** Every write also publishes the events that the diagnosis recorded, in the same transaction. */
public interface DiagnosisRepository {

    Optional<BuildDiagnosis> find(WorkItemId workItemId);

    /**
     * Stores a new diagnosis unless the pull request, or the watched branch, has one that has not ended: then nothing
     * is stored, and the answer is the work item of the other one. Two calls at the same time cannot both store one.
     * Joins the transaction of the caller, if there is one.
     */
    Optional<WorkItemId> insertUnlessInProgress(BuildDiagnosis diagnosis);

    /** The work item of the diagnosis of this pull request that has not ended. */
    Optional<WorkItemId> findInProgress(String github, int number);

    /** The latest diagnosis of this commit. */
    Optional<WorkItemId> findByCommit(String github, String commit);

    /** Those that wait for a repetition of their build. */
    List<WorkItemId> findRepeating();

    /**
     * Loads, changes and stores the diagnosis in one transaction, holding a lock on its row. If {@code change}
     * returns false, nothing is kept; if it returns true, {@code alongside} runs in the same transaction: if it
     * fails, neither is kept.
     */
    boolean update(WorkItemId workItemId, Predicate<BuildDiagnosis> change, Runnable alongside);
}
