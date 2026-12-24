package dev.asf.changedelivery.core.domain.model;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What the factory knows about the pull request after it opened: the branch as it last imported it, who wrote it,
 * and which feedback it already returned, so that each piece of feedback returns once.
 *
 * <p>{@code importedHead} is the head of the branch that the current round starts from, {@code importedBase} the
 * commit that the imported change is based on, and {@code importedConflict} whether the base branch moved and the
 * change conflicts with it. {@code authors} are the people who wrote commits up to {@code importedHead};
 * {@code factoryCommits} the commits that the factory pushed itself. {@code lastReviewId}, {@code lastChecksHead}
 * and {@code lastConflictBase} mark what was returned. {@code roundAt} is the date of the commit of the current
 * round, which stays the same however often the round is delivered. {@code peopleCommitted} says whether people
 * changed the merged branch, by a commit or inside a merge commit, other than by bringing in the base branch; it is
 * null before the merge and if that is not known.
 */
public record Follow(
        String importedHead,
        String importedBase,
        boolean importedConflict,
        Set<String> authors,
        Set<String> factoryCommits,
        long lastReviewId,
        String lastChecksHead,
        String lastConflictBase,
        Instant checkedAt,
        String mergeCommit,
        Boolean peopleCommitted,
        Instant roundAt,
        List<FeedbackRecord> feedback) {

    public static final Follow NONE =
            new Follow(null, null, false, Set.of(), Set.of(), 0, null, null, null, null, null, null, List.of());

    public Follow {
        authors = Set.copyOf(authors);
        factoryCommits = Set.copyOf(factoryCommits);
        feedback = List.copyOf(feedback);
    }

    public Follow withFactoryCommits(List<String> commits) {
        var all = new LinkedHashSet<>(factoryCommits);
        all.addAll(commits);
        return new Follow(
                importedHead, importedBase, importedConflict, authors, all, lastReviewId, lastChecksHead,
                lastConflictBase, checkedAt, mergeCommit, peopleCommitted, roundAt, feedback);
    }

    public Follow withCheckedAt(Instant at) {
        return new Follow(
                importedHead, importedBase, importedConflict, authors, factoryCommits, lastReviewId, lastChecksHead,
                lastConflictBase, at, mergeCommit, peopleCommitted, roundAt, feedback);
    }

    public Follow withMergeCommit(String commit) {
        return new Follow(
                importedHead, importedBase, importedConflict, authors, factoryCommits, lastReviewId, lastChecksHead,
                lastConflictBase, checkedAt, commit, peopleCommitted, roundAt, feedback);
    }

    public Follow withPeopleCommitted(boolean committed) {
        return new Follow(
                importedHead, importedBase, importedConflict, authors, factoryCommits, lastReviewId, lastChecksHead,
                lastConflictBase, checkedAt, mergeCommit, committed, roundAt, feedback);
    }

    public Follow withRoundAt(Instant at) {
        return new Follow(
                importedHead, importedBase, importedConflict, authors, factoryCommits, lastReviewId, lastChecksHead,
                lastConflictBase, checkedAt, mergeCommit, peopleCommitted, at, feedback);
    }

    /** The branch that people and the factory have written so far is the starting point of the next round. */
    public Follow imported(
            String head,
            String base,
            boolean conflict,
            Set<String> people,
            long reviewId,
            String checksHead,
            String conflictBase,
            FeedbackRecord returned) {
        var all = new ArrayList<>(feedback);
        all.add(returned);
        return new Follow(
                head, base, conflict, people, factoryCommits, Math.max(lastReviewId, reviewId),
                checksHead == null ? lastChecksHead : checksHead,
                conflictBase == null ? lastConflictBase : conflictBase,
                checkedAt, mergeCommit, peopleCommitted, roundAt, all);
    }
}
