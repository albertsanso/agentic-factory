package dev.asf.changedelivery.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.asf.changedelivery.core.domain.port.SourceHost.Check;
import dev.asf.changedelivery.core.domain.port.SourceHost.PullRequestState;
import dev.asf.changedelivery.core.domain.port.SourceHost.Review;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MergeReadinessTest {

    private List<String> named = List.of("build", "test");
    private List<Check> checks = List.of(check("build", "success"), check("test", "success"));
    private BuildJudge.Outcome outcome = BuildJudge.Outcome.PASSED;
    private String deliveredHead = "head";
    private Set<String> authors = Set.of();
    private final List<Review> reviews = new ArrayList<>();
    private boolean draft;
    private String state = "clean";

    @Test
    void allowsAPullRequestThatNobodyTouchedAndWhoseChecksPassed() {
        assertEquals(List.of(), holds());
        // Blocked may mean a rule that the App can bypass: the platform is asked.
        state = "blocked";
        assertEquals(List.of(), holds());
    }

    @Test
    void waitsForEachNamedCheckThatIsMissingOrRunsAndHoldsForOneThatDidNotSucceed() {
        checks = List.of(check("build", "success"));
        assertEquals(List.of("CHECK_WAITING:true"), holds());
        checks = List.of(check("build", "success"), check("test", null));
        assertEquals(List.of("CHECK_WAITING:true"), holds());
        for (var conclusion : List.of("failure", "skipped", "cancelled", "neutral")) {
            checks = List.of(check("build", "success"), check("test", conclusion));
            assertEquals(List.of("CHECK_NOT_PASSED:false"), holds(), conclusion);
        }
        // Of two checks with one name, both count.
        checks = List.of(check("build", "success"), check("test", "success"), check("test", "failure"));
        assertEquals(List.of("CHECK_NOT_PASSED:false"), holds());
    }

    @Test
    void holdsAFlakyBuildAndARepositoryThatNamesNoChecks() {
        outcome = BuildJudge.Outcome.FLAKY;
        assertEquals(List.of("CHECK_FLAKY:false"), holds());
        outcome = BuildJudge.Outcome.REPEATING;
        assertEquals(List.of("CHECK_WAITING:true"), holds());
        named = List.of();
        assertEquals(List.of("NO_CHECKS_NAMED:false"), holds());
    }

    @Test
    void leavesItToPeopleOnceTheyTookPart() {
        deliveredHead = "other";
        assertEquals(List.of("HEAD_MOVED:false"), holds());
        deliveredHead = null;
        assertEquals(List.of("PEOPLE_COMMITTED:false"), holds());
        deliveredHead = "head";
        authors = Set.of("bob");
        assertEquals(List.of("PEOPLE_COMMITTED:false"), holds());
    }

    @Test
    void holdsEveryReviewOfAPersonButAnApproval() {
        reviews.add(review("ann", "APPROVED"));
        reviews.add(review("robot[bot]", "CHANGES_REQUESTED"));
        assertEquals(List.of(), holds());
        for (var stateOfReview : List.of("COMMENTED", "CHANGES_REQUESTED", "DISMISSED", "PENDING")) {
            reviews.clear();
            reviews.add(review("ann", stateOfReview));
            reviews.add(review("ann", "APPROVED"));
            assertEquals(List.of("PEOPLE_REVIEWED:false"), holds(), stateOfReview);
        }
        reviews.clear();
        reviews.add(review(null, "COMMENTED"));
        assertEquals(List.of("PEOPLE_REVIEWED:false"), holds());
    }

    @Test
    void holdsADraftAndAConflictAndWaitsWhileThePlatformComputes() {
        draft = true;
        assertEquals(List.of("DRAFT:false"), holds());
        draft = false;
        state = "draft";
        assertEquals(List.of("DRAFT:false"), holds());
        state = "dirty";
        assertEquals(List.of("CONFLICT:false"), holds());
        state = "unknown";
        assertEquals(List.of("PLATFORM_COMPUTING:true"), holds());
    }

    private List<String> holds() {
        var pullRequest = new PullRequestState(
                true, false, null, "head", "main", state, null, null, null, null, null, null, draft);
        return MergeReadiness.holds(
                        named, pullRequest, deliveredHead, authors, reviews,
                        new BuildJudge.Judgement(outcome, List.of(), false, checks))
                .stream()
                .map(hold -> hold.code() + ":" + hold.waiting())
                .toList();
    }

    private static Check check(String name, String conclusion) {
        return new Check(name, conclusion != null, "failure".equals(conclusion), null, null, conclusion, 0, null);
    }

    private static Review review(String login, String state) {
        return new Review(1, login, state, "", List.of());
    }
}
