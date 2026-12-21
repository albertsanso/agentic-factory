package dev.asf.changedelivery.core.domain.port;

import dev.asf.platform.kernel.Patch;
import java.time.Instant;
import java.util.List;

/** Builds the commit of a change and pushes it. */
public interface Workspace {

    /**
     * Pushes one commit with {@code patch} on {@code baseCommit} to {@code branch}, replacing what the branch
     * held, and returns its ID. The same arguments give the same commit. Nothing but this branch changes. Only for
     * the first delivery: once the pull request is open, {@link #update} adds to the branch.
     */
    String push(
            Credential credential,
            String repository,
            String baseCommit,
            Patch patch,
            String branch,
            String message,
            Instant date);

    /**
     * What the branch holds as the starting point of the next round: the change of its head {@code head} against
     * {@code mergeBase}, or, if {@code conflict}, the same change against {@code base}, the head of the base
     * branch, for a three-way merge. A change that is too large, or an unreachable commit, throws.
     */
    ImportedChange importBranch(
            Credential credential,
            String repository,
            String head,
            String base,
            String mergeBase,
            boolean conflict);

    /**
     * Adds the change as a commit on top of {@code importedHead}: its tree is {@code baseCommit} with {@code patch}
     * applied, its parents {@code importedHead} and, if not null, {@code extraParent}. Author, committer, date and
     * message are fixed, so the same arguments build the same commit. Then:
     *
     * <ul>
     *   <li>the branch is that commit: nothing to push, it was pushed before a crash;
     *   <li>the branch is {@code importedHead}: pushes the commit;
     *   <li>otherwise people pushed meanwhile: merges their head and the commit, with a fixed identity and date,
     *       and pushes the merge.
     * </ul>
     *
     * Never forces a push. A change with conflict markers, or a merge that conflicts, throws
     * {@code DeliveryRefused} naming the files, and changes nothing on the platform. A push that the platform
     * rejects because the branch moved throws a transient exception, so that the caller repeats it.
     */
    Update update(
            Credential credential,
            String repository,
            String branch,
            String baseCommit,
            Patch patch,
            String importedHead,
            String extraParent,
            String message,
            Instant date);

    /** The change that a round starts from. {@code threeWay}, with the files in {@code conflictFiles}, if it conflicts
     * with {@code baseCommit}.
     */
    record ImportedChange(String baseCommit, Patch patch, boolean threeWay, List<String> conflictFiles) {}

    /** {@code head} is where the branch is after the update; {@code made} the commits that the factory made. */
    record Update(String head, List<String> made) {}
}
