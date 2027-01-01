package dev.asf.changedelivery.core.domain.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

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

    /**
     * Asks the platform once to merge the pull request, only if its head is still {@code head}, with the method
     * {@code method} ({@code merge}, {@code squash} or {@code rebase}). It is never repeated by itself: a failure
     * that leaves unknown whether it merged is thrown, and a later look finds out.
     */
    default MergeAnswer merge(
            Credential credential,
            String repository,
            int number,
            String head,
            String method,
            String title,
            String message) {
        throw new UnsupportedOperationException();
    }

    /** What the platform said when asked to merge. */
    sealed interface MergeAnswer {

        record Merged(String commit) implements MergeAnswer {}

        /** The head is not the one that was named. */
        record HeadMoved() implements MergeAnswer {}

        /** The platform does not merge, for {@code reason} in its words. */
        record Refused(String reason) implements MergeAnswer {}
    }

    /** The state of the pull request. */
    PullRequestState pullRequest(Credential credential, String repository, int number);

    /** The commits of the pull request, oldest first. */
    List<Commit> commits(Credential credential, String repository, int number);

    /** The login under which the factory itself appears on the platform. */
    String ownLogin();

    /**
     * Posts one review that only comments: it neither approves nor requests changes. {@code commit} is the one the
     * comments are on. Returns the address of the review.
     *
     * @throws dev.asf.changedelivery.core.LinesRefused if the platform refuses the review with its comments
     */
    String postReview(
            Credential credential,
            String repository,
            int number,
            String commit,
            String body,
            List<LineComment> comments);

    /** A comment on a line of the file as the pull request leaves it. */
    record LineComment(String path, int line, String body) {}

    /** The reviews of the pull request, oldest first, each with its comments. */
    List<Review> reviews(Credential credential, String repository, int number);

    /** Whether {@code login} may write to the repository: it has {@code write}, {@code maintain} or {@code admin}. */
    boolean canWrite(Credential credential, String repository, String login);

    /** The commit that the branch points to. */
    String branchHead(Credential credential, String repository, String branch);

    /** The full SHA of the commit that {@code ref}, a SHA, a short one, a tag or a branch, names. */
    String commit(Credential credential, String repository, String ref);

    /** The newest commit that {@code base} and {@code head} have in common. */
    String mergeBase(Credential credential, String repository, String base, String head);

    /**
     * The checks and commit statuses of {@code commit}, with the end of the log of each failed one. Empty if there
     * are none, or if the credential may not read them, which the host reports once. Only the latest attempt of a
     * check that was run again is among them.
     */
    default List<Check> checks(Credential credential, String repository, String commit) {
        return checks(credential, repository, commit, LogSize.FEEDBACK);
    }

    /** {@link #checks(Credential, String, String)} with logs of at most {@code log}. */
    List<Check> checks(Credential credential, String repository, String commit, LogSize log);

    /**
     * The builds (workflow runs) of {@code commit}. Empty if there are none, or if the credential may not read them,
     * which the host reports once.
     */
    List<Build> builds(Credential credential, String repository, String commit);

    /**
     * Runs the failed jobs of a build again, and those that depend on them. It uses a credential of its own, which
     * can do nothing but that. Returns false if the platform does not allow it.
     */
    boolean rerun(String repository, long build);

    /** How much of the end of a log is kept. */
    record LogSize(int lines, int bytes) {

        /** For the feedback on a pull request of the factory. */
        public static final LogSize FEEDBACK = new LogSize(200, 8 * 1024);

        /** For the diagnosis of a build. */
        public static final LogSize DIAGNOSIS = new LogSize(1_000, 24 * 1024);
    }

    /**
     * One build of a commit. {@code checkSuite} is the one that its jobs are checks of; {@code attempt} is 1 for the
     * first run of it and one more for each time it was run again.
     */
    record Build(long id, long checkSuite, int attempt, boolean completed) {}

    /**
     * The commits from {@code since}, not included, to {@code head}, the newest {@code max} of them, oldest first.
     * Without {@code since}, only {@code head}.
     */
    List<CommitSummary> commitsSince(Credential credential, String repository, String since, String head, int max);

    /** The comments on a commit, oldest first. */
    List<CommitComment> commitComments(Credential credential, String repository, String commit);

    /** Comments on a commit and returns the address of the comment. */
    String commentOnCommit(Credential credential, String repository, String commit, String body);

    /** {@code author} is the login, or the name where the platform linked no account; {@code login} may be null. */
    record CommitSummary(String sha, String subject, String author, String login) {}

    record CommitComment(String login, String body, String url) {}

    /** The most commits that a range between two releases can have along its first parents. */
    int MAX_FIRST_PARENTS = 2_000;

    /**
     * How the commit {@code head} stands to the commit {@code base}, and all commits that {@code head} has and
     * {@code base} has not, oldest first. The list is never cut.
     *
     * @throws dev.asf.changedelivery.core.DeliveryRefused also if more than {@link #MAX_FIRST_PARENTS} of them follow
     *     each other from {@code head} along the first parents
     */
    Comparison compare(Credential credential, String repository, String base, String head);

    /** The pull requests that hold {@code commit}, merged or not; none for a commit that was pushed directly. */
    List<LinkedPullRequest> pullRequestsOf(Credential credential, String repository, String commit);

    /** The commit that the tag names, through its tag object if it is annotated; empty if there is no such tag. */
    Optional<String> taggedCommit(Credential credential, String repository, String tag);

    /**
     * Creates an annotated tag of {@code commit}. False, and nothing changes, if a tag of that name exists. A tag is
     * never moved or removed.
     */
    boolean createTag(Credential credential, String repository, String tag, String commit, String message);

    /**
     * A credential that can only read deployments, or empty if the installation did not accept that right, which the
     * host reports once. It is asked for by itself, so that an installation without it keeps everything else.
     */
    Optional<Credential> deploymentCredential(String repository);

    /** The newest 100 deployments of the repository, the newest first; empty if they may not be read. */
    List<Deployment> deployments(Credential credential, String repository);

    /** What the platform said of one deployment, the newest first; empty if it may not be read. */
    List<DeploymentStatus> deploymentStatuses(Credential credential, String repository, long deployment);

    record Deployment(long id, String commit, String environment, Instant createdAt) {}

    /** {@code state} is the platform's own word, such as {@code success}, and {@code url} may be null. */
    record DeploymentStatus(String state, Instant at, String url) {}

    record Comparison(Relation relation, List<ComparedCommit> commits) {

        public Comparison {
            commits = List.copyOf(commits);
        }

        /** Of the head to the base. Only {@code AHEAD} and {@code IDENTICAL} say that the head descends from it. */
        public enum Relation {
            AHEAD,
            IDENTICAL,
            BEHIND,
            DIVERGED
        }

        public boolean descends() {
            return relation == Relation.AHEAD || relation == Relation.IDENTICAL;
        }
    }

    /** {@code author} is the login, or the name where the platform linked no account. */
    record ComparedCommit(String sha, List<String> parents, String subject, String author) {

        public ComparedCommit {
            parents = List.copyOf(parents);
        }
    }

    /** {@code mergeCommit} is null for one that was not merged. */
    record LinkedPullRequest(
            int number, String url, String title, boolean merged, String baseBranch, String mergeCommit) {}

    record PullRequest(int number, String url) {}

    /**
     * {@code mergeableState} is the platform's own word ({@code dirty} for a conflict with the base branch,
     * {@code unknown} while it computes). {@code mergeCommit} is set only for a merged pull request, and
     * {@code mergedBy} is the login of the account that merged it, null if the platform names none.
     * {@code headRepository} is the {@code owner/name} of the repository that holds its branch, null if that one is
     * gone. {@code author}, {@code title} and {@code body} are what the person who opened it wrote.
     */
    record PullRequestState(
            boolean open,
            boolean merged,
            String mergeCommit,
            String head,
            String baseBranch,
            String mergeableState,
            String mergedBy,
            String headRepository,
            String author,
            String title,
            String body,
            String url,
            boolean draft) {

        /** A pull request that is no draft. */
        public PullRequestState(
                boolean open,
                boolean merged,
                String mergeCommit,
                String head,
                String baseBranch,
                String mergeableState,
                String mergedBy,
                String headRepository,
                String author,
                String title,
                String body,
                String url) {
            this(open, merged, mergeCommit, head, baseBranch, mergeableState, mergedBy, headRepository, author, title,
                    body, url, false);
        }

        /** A pull request of which only its state matters. */
        public PullRequestState(
                boolean open,
                boolean merged,
                String mergeCommit,
                String head,
                String baseBranch,
                String mergeableState,
                String mergedBy) {
            this(open, merged, mergeCommit, head, baseBranch, mergeableState, mergedBy, null, null, null, null, null);
        }
    }

    /**
     * A login is null when the platform could not link the address of the commit to an account. {@code parents} are
     * the IDs of its parents, in their order.
     */
    record Commit(
            String sha,
            String authorLogin,
            String authorName,
            String committerLogin,
            String committerName,
            List<String> parents) {

        public Commit {
            parents = List.copyOf(parents);
        }

        /** A commit that is no merge, and whose parent does not matter. */
        public Commit(String sha, String authorLogin, String authorName, String committerLogin, String committerName) {
            this(sha, authorLogin, authorName, committerLogin, committerName, List.of());
        }

        /** Whether it brings two lines of commits together, as a merge of the base branch does. */
        public boolean merge() {
            return parents.size() > 1;
        }
    }

    record Review(long id, String login, String state, String body, List<ReviewComment> comments, String url) {

        public Review(long id, String login, String state, String body, List<ReviewComment> comments) {
            this(id, login, state, body, comments, null);
        }
    }

    record ReviewComment(String path, Integer line, String body) {}

    /**
     * {@code log} is the end of the log, or null when the check has none or has not failed. {@code conclusion} is the
     * platform's own word, such as {@code failure} or {@code cancelled}, null while it runs. {@code checkSuite} is 0
     * and {@code url} null where the platform names none. A check that was cancelled is completed and not failed.
     */
    record Check(
            String name,
            boolean completed,
            boolean failed,
            String summary,
            String log,
            String conclusion,
            long checkSuite,
            String url) {

        public Check(String name, boolean completed, boolean failed, String summary, String log) {
            this(name, completed, failed, summary, log, failed ? "failure" : completed ? "success" : null, 0, null);
        }

        public boolean cancelled() {
            return "cancelled".equals(conclusion);
        }
    }
}
