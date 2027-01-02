package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;
import java.util.Optional;

/** Used by governance to judge what the runs of a work item produced. */
public interface StageResults {

    Results of(WorkItemId workItemId);

    /**
     * The changes that the previous round of {@code stage} left: those of its latest finished run other than
     * {@code current} that had any. Empty if there was no earlier round.
     */
    default Optional<CodeChange> previousChange(WorkItemId workItemId, String stage, RunId current) {
        throw new UnsupportedOperationException();
    }

    /**
     * The change that was imported last from the branch of the pull request, with what people committed there.
     * Empty if none was imported.
     */
    default Optional<CodeChange> importedChange(WorkItemId workItemId) {
        throw new UnsupportedOperationException();
    }

    /** The latest report of each stage, taken apart, in the order in which these were written. */
    default List<AgentReport> agentReports(WorkItemId workItemId) {
        throw new UnsupportedOperationException();
    }

    /**
     * Every version of the specification of the work item, oldest first; empty if no run wrote one. The last is the
     * approved one whenever a stage after that of the specification runs: only that stage writes one, and its gate comes
     * before anything else.
     */
    default List<Specification> specifications(WorkItemId workItemId) {
        throw new UnsupportedOperationException();
    }

    /** The latest incident report of the work item, or empty if no run wrote one. */
    default Optional<IncidentReport> incidentReport(WorkItemId workItemId) {
        return Optional.empty();
    }

    /** The latest diagnosis of the work item, or empty if no run wrote one. */
    default Optional<Diagnosis> diagnosis(WorkItemId workItemId) {
        throw new UnsupportedOperationException();
    }

    /** The draft of release notes that the run of {@code draftId} wrote, or empty if it stored nothing. */
    default Optional<ReleaseNotes> releaseNotes(WorkItemId draftId) {
        throw new UnsupportedOperationException();
    }

    /** What the run of the proposal {@code proposalId} proposed, or empty if it stored nothing. */
    default Optional<ScopeProposal> scopeProposal(WorkItemId proposalId) {
        throw new UnsupportedOperationException();
    }

    /** The latest plan of the work item, or empty if no run wrote one. */
    default Optional<Plan> plan(WorkItemId workItemId) {
        throw new UnsupportedOperationException();
    }

    /**
     * {@code changes} are those after the last finished stage that had any. {@code reports} holds the latest
     * report of each stage, in the order in which these were written. {@code claim} is the highest that any
     * finished run made.
     */
    record Results(Optional<CodeChange> changes, List<StageOutput> reports, Optional<RiskClaim> claim) {}
}
