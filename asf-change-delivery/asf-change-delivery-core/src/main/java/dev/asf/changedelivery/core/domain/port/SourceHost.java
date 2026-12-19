package dev.asf.changedelivery.core.domain.port;

import java.util.List;

/**
 * The platform that holds the repository and its pull requests. {@code repository} is {@code owner/name}. A
 * permanent failure throws {@code DeliveryRefused}; anything else, such as an answer that is not there or a rate
 * limit, may pass when repeated.
 */
public interface SourceHost {

    /** A credential for this repository alone, which expires within an hour. */
    Credential credential(String repository);

    String defaultBranch(Credential credential, String repository);

    /**
     * Opens a pull request of {@code branch} against {@code base}, or returns the one that exists for the branch,
     * whether it is open or closed.
     */
    PullRequest openPullRequest(
            Credential credential, String repository, String branch, String base, String title, String body);

    /**
     * Closes the pull request of {@code branch}, if there is one, and deletes the branch if {@code deleteBranch}.
     * Repeating it is harmless.
     */
    void withdraw(Credential credential, String repository, String branch, boolean deleteBranch);

    /** The state of the pull request. */
    PullRequestState pullRequest(Credential credential, String repository, int number);

    /** The commits of the pull request, oldest first. */
    List<Commit> commits(Credential credential, String repository, int number);

    /** The reviews of the pull request, oldest first, each with its comments. */
    List<Review> reviews(Credential credential, String repository, int number);

    /** Whether {@code login} may write to the repository: it has {@code write}, {@code maintain} or {@code admin}. */
    boolean canWrite(Credential credential, String repository, String login);

    /** The commit that the branch points to. */
    String branchHead(Credential credential, String repository, String branch);

    /** The newest commit that {@code base} and {@code head} have in common. */
    String mergeBase(Credential credential, String repository, String base, String head);

    /**
     * The checks and commit statuses of {@code commit}, with the end of the log of each failed one. Empty if there
     * are none, or if the credential may not read them, which the host reports once.
     */
    List<Check> checks(Credential credential, String repository, String commit);

    record PullRequest(int number, String url) {}

    /**
     * {@code mergeableState} is the platform's own word ({@code dirty} for a conflict with the base branch,
     * {@code unknown} while it computes). {@code mergeCommit} is set only for a merged pull request, and
     * {@code mergedBy} is the login of the account that merged it, null if the platform names none.
     */
    record PullRequestState(
            boolean open,
            boolean merged,
            String mergeCommit,
            String head,
            String baseBranch,
            String mergeableState,
            String mergedBy) {}

    /** A login is null when the platform could not link the address of the commit to an account. */
    record Commit(String sha, String authorLogin, String authorName, String committerLogin, String committerName) {}

    record Review(long id, String login, String state, String body, List<ReviewComment> comments) {}

    record ReviewComment(String path, Integer line, String body) {}

    /** {@code log} is the end of the log, or null when the check has none or has not failed. */
    record Check(String name, boolean completed, boolean failed, String summary, String log) {}
}
