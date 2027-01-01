package dev.asf.changedelivery.core.application;

import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The platform, as a test sets it up. */
final class FakeHost implements SourceHost {

    private static final class Token implements Credential {}

    final List<String> calls = new ArrayList<>();
    final List<String> withdrawn = new ArrayList<>();
    final List<Boolean> deletedBranch = new ArrayList<>();
    int opened;
    String refuseCredential;
    Runnable beforeOpening = () -> {};

    PullRequestState state = new PullRequestState(true, false, null, "head-1", "main", "clean", null);
    List<Commit> commits = new ArrayList<>();
    List<Review> reviews = new ArrayList<>();
    Set<String> writers = new HashSet<>();
    final List<String> permissionLookups = new ArrayList<>();
    Map<String, String> branchHeads = new HashMap<>(Map.of("main", "base-1"));
    String mergeBase = "merge-base-1";
    List<Check> checks = new ArrayList<>();
    RuntimeException unavailable;
    /** Fails only the reading of the commits. */
    RuntimeException commitsUnavailable;
    /** Fails only the question where two commits parted. */
    RuntimeException mergeBaseUnavailable;

    @Override
    public Credential credential(String repository) {
        if (refuseCredential != null) {
            throw new DeliveryRefused(refuseCredential);
        }
        return new Token();
    }

    @Override
    public String defaultBranch(Credential credential, String repository) {
        return "trunk";
    }

    @Override
    public synchronized PullRequest openPullRequest(
            Credential credential, String repository, String branch, String base, String title, String body) {
        beforeOpening.run();
        calls.add("open " + branch + " " + base);
        opened++;
        return new PullRequest(opened, "https://example.test/pull/" + opened);
    }

    @Override
    public void withdraw(Credential credential, String repository, String branch, boolean deleteBranch) {
        withdrawn.add(branch);
        deletedBranch.add(deleteBranch);
    }

    @Override
    public PullRequestState pullRequest(Credential credential, String repository, int number) {
        fail();
        return state;
    }

    @Override
    public List<Commit> commits(Credential credential, String repository, int number) {
        fail();
        if (commitsUnavailable != null) {
            throw commitsUnavailable;
        }
        return commits;
    }

    @Override
    public List<Review> reviews(Credential credential, String repository, int number) {
        fail();
        return reviews;
    }

    final List<PostedReview> posted = new ArrayList<>();
    RuntimeException refuseLines;
    RuntimeException refusePosting;
    Runnable afterPosting = () -> {};

    record PostedReview(int number, String commit, String body, List<LineComment> comments) {}

    /** What the platform answers to a request to merge, and every request, as head and method. */
    MergeAnswer mergeAnswer = new MergeAnswer.Merged("merge-9");
    final List<String> merges = new ArrayList<>();
    RuntimeException mergeFails;
    Runnable whileMerging = () -> {};

    @Override
    public MergeAnswer merge(
            Credential credential,
            String repository,
            int number,
            String head,
            String method,
            String title,
            String message) {
        merges.add(head + " " + method + " " + title + " | " + message);
        whileMerging.run();
        if (mergeFails != null) {
            throw mergeFails;
        }
        return mergeAnswer;
    }

    @Override
    public String ownLogin() {
        return "asf[bot]";
    }

    @Override
    public String postReview(
            Credential credential,
            String repository,
            int number,
            String commit,
            String body,
            List<LineComment> comments) {
        fail();
        if (refusePosting != null) {
            throw refusePosting;
        }
        if (refuseLines != null && !comments.isEmpty()) {
            throw refuseLines;
        }
        posted.add(new PostedReview(number, commit, body, comments));
        var url = "https://example.test/pull/" + number + "#review-" + posted.size();
        reviews = new ArrayList<>(reviews);
        reviews.add(new Review(posted.size(), ownLogin(), "COMMENTED", body, List.of(), url));
        afterPosting.run();
        return url;
    }

    @Override
    public boolean canWrite(Credential credential, String repository, String login) {
        permissionLookups.add(login);
        return writers.contains(login);
    }

    @Override
    public String branchHead(Credential credential, String repository, String branch) {
        return branchHeads.get(branch);
    }

    @Override
    public String mergeBase(Credential credential, String repository, String base, String head) {
        if (mergeBaseUnavailable != null) {
            throw mergeBaseUnavailable;
        }
        return mergeBase;
    }

    /** What a commit of its own reads; other commits read {@link #checks}. */
    final Map<String, List<Check>> checksOf = new HashMap<>();
    final Map<String, List<Build>> buildsOf = new HashMap<>();
    final List<Long> reruns = new ArrayList<>();
    final List<LogSize> logSizes = new ArrayList<>();
    boolean rerunAllowed = true;
    RuntimeException rerunFails;

    @Override
    public List<Check> checks(Credential credential, String repository, String commit, LogSize log) {
        fail();
        logSizes.add(log);
        return checksOf.getOrDefault(commit, checks);
    }

    @Override
    public List<Build> builds(Credential credential, String repository, String commit) {
        fail();
        return buildsOf.getOrDefault(commit, List.of());
    }

    @Override
    public java.util.Optional<Credential> deploymentCredential(String repository) {
        return java.util.Optional.of(new Token());
    }

    /** By {@code owner/name}, the newest first as the platform lists them. */
    public final java.util.Map<String, List<Deployment>> deployed = new java.util.HashMap<>();
    public final java.util.Map<Long, List<DeploymentStatus>> statuses = new java.util.HashMap<>();

    @Override
    public List<Deployment> deployments(Credential credential, String repository) {
        return deployed.getOrDefault(repository, List.of());
    }

    @Override
    public List<DeploymentStatus> deploymentStatuses(Credential credential, String repository, long deployment) {
        return statuses.getOrDefault(deployment, List.of());
    }

    @Override
    public boolean rerun(String repository, long build) {
        fail();
        if (rerunFails != null) {
            throw rerunFails;
        }
        if (!rerunAllowed) {
            return false;
        }
        reruns.add(build);
        return true;
    }

    List<CommitSummary> since = new ArrayList<>();
    final Map<String, List<CommitComment>> commitComments = new HashMap<>();

    @Override
    public List<CommitSummary> commitsSince(
            Credential credential, String repository, String sinceCommit, String head, int max) {
        fail();
        return since;
    }

    @Override
    public List<CommitComment> commitComments(Credential credential, String repository, String commit) {
        fail();
        return commitComments.getOrDefault(commit, List.of());
    }

    @Override
    public String commentOnCommit(Credential credential, String repository, String commit, String body) {
        fail();
        if (refusePosting != null) {
            throw refusePosting;
        }
        var comments = new ArrayList<>(commitComments.getOrDefault(commit, List.of()));
        var url = "https://example.test/commit/" + commit + "#comment-" + (comments.size() + 1);
        comments.add(new CommitComment(ownLogin(), body, url));
        commitComments.put(commit, comments);
        afterPosting.run();
        return url;
    }

    private void fail() {
        if (unavailable != null) {
            throw unavailable;
        }
    }

    /** By tag or short SHA; anything else names itself. */
    public final java.util.Map<String, String> refs = new java.util.HashMap<>();

    /** By {@code base...head}. */
    public final java.util.Map<String, Comparison> comparisons = new java.util.HashMap<>();

    /** By commit; a commit that is not here has none. */
    public final java.util.Map<String, List<LinkedPullRequest>> pullRequestsOfCommits = new java.util.HashMap<>();

    @Override
    public Comparison compare(Credential credential, String repository, String base, String head) {
        var found = comparisons.get(base + "..." + head);
        if (found == null) {
            throw new dev.asf.changedelivery.core.DeliveryRefused("No comparison of " + base + " with " + head);
        }
        return found;
    }

    @Override
    public List<LinkedPullRequest> pullRequestsOf(Credential credential, String repository, String commit) {
        return pullRequestsOfCommits.getOrDefault(commit, List.of());
    }

    /** By {@code owner/name} and tag, the commit that it names. */
    public final java.util.Map<String, String> tags = new java.util.TreeMap<>();
    public final java.util.Map<String, String> tagMessages = new java.util.TreeMap<>();
    /** Why the platform refuses to tag a repository. */
    public final java.util.Map<String, String> tagsRefused = new java.util.HashMap<>();
    /** A repository whose tagging fails this once, as when the process stops. */
    public String stopsAt;

    @Override
    public java.util.Optional<String> taggedCommit(Credential credential, String repository, String tag) {
        return java.util.Optional.ofNullable(tags.get(repository + " " + tag));
    }

    @Override
    public boolean createTag(
            Credential credential, String repository, String tag, String commit, String message) {
        if (repository.equals(stopsAt)) {
            stopsAt = null;
            throw new IllegalStateException("stopped");
        }
        if (tagsRefused.containsKey(repository)) {
            throw new dev.asf.changedelivery.core.DeliveryRefused(tagsRefused.get(repository));
        }
        if (tags.putIfAbsent(repository + " " + tag, commit) != null) {
            return false;
        }
        tagMessages.put(repository + " " + tag, message);
        return true;
    }

    @Override
    public String commit(Credential credential, String repository, String ref) {
        return refs.getOrDefault(ref, ref);
    }
}
