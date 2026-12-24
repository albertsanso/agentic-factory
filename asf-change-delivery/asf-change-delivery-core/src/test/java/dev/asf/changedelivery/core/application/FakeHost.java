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

    @Override
    public List<Check> checks(Credential credential, String repository, String commit) {
        fail();
        return checks;
    }

    private void fail() {
        if (unavailable != null) {
            throw unavailable;
        }
    }
}
