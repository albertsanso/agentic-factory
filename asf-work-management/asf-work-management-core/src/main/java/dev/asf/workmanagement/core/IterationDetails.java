package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.Capacity;
import dev.asf.workmanagement.core.domain.model.Deferral;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.Judgment;
import dev.asf.workmanagement.core.domain.model.Proposal;
import dev.asf.workmanagement.core.domain.model.ScopeChange;
import dev.asf.workmanagement.core.domain.model.ScopeDecision;
import dev.asf.workmanagement.core.domain.model.Submission;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * An iteration as people read it. {@code removed} has the requirements that a person took out, by number, with their
 * name. {@code obstacle} says why it cannot start yet, or is null, and so is
 * {@code report} before it starts.
 */
public record IterationDetails(
        Iteration.State state,
        Capacity capacity,
        Scope.Use use,
        List<Scope.Excess> excess,
        List<Committed> commitments,
        Map<Integer, String> removed,
        Approval approval,
        List<RequirementDetails.Work> work,
        List<String> repositoriesWithoutPullRequests,
        Set<IterationAction> actions,
        String obstacle,
        IterationReport report,
        List<Change> changes,
        LastProposal proposal) {

    /** The last proposal that somebody asked for, with the titles of the requirements that it left out. */
    public record LastProposal(
            Proposal.Status status,
            String requestedBy,
            Instant requestedAt,
            String reason,
            List<Judgment> judgments,
            List<Deferral> deferrals,
            Map<Integer, String> titles,
            IterationReport.Cost cost) {}

    /**
     * A change of the scope, submitted or decided. {@code impact} is its effect with the work as it is now, or null once
     * it was decided or the iteration ended; {@code problem} says why it cannot be applied any more, or is null.
     */
    public record Change(
            int id,
            RequirementSummary requirement,
            Integer from,
            Integer to,
            ScopeChange.Status status,
            Submission submission,
            ImpactAnalysis.Impact impact,
            String problem,
            List<String> decidable,
            String reason) {}

    /**
     * {@code latest} is higher than {@code version} if somebody wrote another version, which waits in the backlog.
     * {@code pieces} are the work items of the version, {@code left} how many are not done, and {@code open} the
     * criteria that nothing covers yet. {@code unfinishedDependencies} are the requirements that it waits for, and
     * {@code obstacle} what keeps its work from starting, or null.
     */
    public record Committed(
            RequirementSummary requirement,
            int version,
            int latest,
            String chosenBy,
            boolean carriedOver,
            int left,
            List<String> open,
            List<RequirementDetails.Piece> pieces,
            List<Integer> unfinishedDependencies,
            String obstacle) {}

    /**
     * Who approves the scope. {@code digest} names it as it is now. {@code decidable} are the roles that the reader can
     * decide for, and {@code reason} says why there is none. The submission is null if there is none, and
     * {@code outdated} if the scope changed since. With {@code needsSignature} an approval is a signature.
     */
    public record Approval(
            List<String> requiredRoles,
            List<String> missingRoles,
            String digest,
            String submittedBy,
            Instant submittedAt,
            boolean outdated,
            List<ScopeDecision> decisions,
            List<String> decidable,
            String reason,
            boolean needsSignature) {}
}
