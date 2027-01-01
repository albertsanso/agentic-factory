package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.MergeHold;
import dev.asf.changedelivery.core.domain.port.SourceHost.Check;
import dev.asf.changedelivery.core.domain.port.SourceHost.PullRequestState;
import dev.asf.changedelivery.core.domain.port.SourceHost.Review;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What the platform and the history of the branch say about merging without a person: every named check has passed,
 * the head is the commit that the factory verified, and no person took part. It gives all reasons against and not
 * only the first.
 */
public final class MergeReadiness {

    private MergeReadiness() {}

    /**
     * {@code named} are the checks that the repository names, {@code deliveredHead} the commit that holds exactly the
     * delivered change, null after a round that merged what people pushed, and {@code authors} those who wrote
     * commits of the branch. {@code reviews} are all of the pull request, and {@code build} the judgement of its head.
     */
    public static List<MergeHold> holds(
            List<String> named,
            PullRequestState pullRequest,
            String deliveredHead,
            Set<String> authors,
            List<Review> reviews,
            BuildJudge.Judgement build) {
        var holds = new ArrayList<MergeHold>();
        checks(named, build, holds);
        if (deliveredHead == null || !authors.isEmpty()) {
            holds.add(new MergeHold("PEOPLE_COMMITTED", "People committed to the branch"));
        } else if (!deliveredHead.equals(pullRequest.head())) {
            holds.add(new MergeHold("HEAD_MOVED", "The branch is not at the commit that the factory verified"));
        }
        reviewed(reviews, holds);
        if (pullRequest.draft() || "draft".equals(pullRequest.mergeableState())) {
            holds.add(new MergeHold("DRAFT", "The pull request is a draft"));
        }
        if ("dirty".equals(pullRequest.mergeableState())) {
            holds.add(new MergeHold("CONFLICT", "The branch conflicts with the base branch"));
        } else if ("unknown".equals(pullRequest.mergeableState())) {
            holds.add(new MergeHold("PLATFORM_COMPUTING", "The platform has not yet said whether it can merge", true));
        }
        return holds;
    }

    /** Without names, a check that was not created yet cannot be told from one that does not exist. */
    private static void checks(List<String> named, BuildJudge.Judgement build, List<MergeHold> holds) {
        if (named.isEmpty()) {
            holds.add(new MergeHold("NO_CHECKS_NAMED", "The repository names no checks that count"));
            return;
        }
        var before = holds.size();
        for (var name : named) {
            var runs = build.checks().stream().filter(check -> check.name().equals(name)).toList();
            if (runs.isEmpty()) {
                holds.add(new MergeHold("CHECK_WAITING", "The check '%s' has not appeared".formatted(name), true));
            } else if (!runs.stream().allMatch(Check::completed)) {
                holds.add(new MergeHold("CHECK_WAITING", "The check '%s' still runs".formatted(name), true));
            } else if (!runs.stream().allMatch(check -> "success".equals(check.conclusion()))) {
                holds.add(new MergeHold("CHECK_NOT_PASSED", "The check '%s' did not succeed".formatted(name)));
            }
        }
        if (build.outcome() == BuildJudge.Outcome.FLAKY) {
            holds.add(new MergeHold(
                    "CHECK_FLAKY", "A check passed only when it was repeated, and the change may have caused that"));
        } else if (holds.size() == before && build.outcome() != BuildJudge.Outcome.PASSED) {
            holds.add(new MergeHold("CHECK_WAITING", "The build has not ended", true));
        }
    }

    /** A person who reviews, other than to approve, decides; so does one whose review was dismissed since. */
    private static void reviewed(List<Review> reviews, List<MergeHold> holds) {
        var people = new LinkedHashSet<String>();
        for (var review : reviews) {
            var login = review.login();
            if (!"APPROVED".equals(review.state()) && (login == null || !login.endsWith("[bot]"))) {
                people.add(login == null ? "somebody" : login);
            }
        }
        if (!people.isEmpty()) {
            holds.add(new MergeHold(
                    "PEOPLE_REVIEWED", "%s reviewed without approving".formatted(String.join(", ", people))));
        }
    }
}
