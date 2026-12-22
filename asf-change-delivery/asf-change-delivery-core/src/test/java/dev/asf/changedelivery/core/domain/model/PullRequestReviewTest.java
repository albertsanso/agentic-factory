package dev.asf.changedelivery.core.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PullRequestReviewTest {

    private static final RunId RUN = new RunId(new UUID(0, 1));
    private static final ImportedPullRequest IMPORTED = new ImportedPullRequest("head", "base", "t", "d", "a");

    @Test
    void aFixedFindingIsDroppedAndOthersStayOpenAndNewOnesGetTheNextNumbers() {
        var first = imported(null);
        first.assess(List.of(
                report("reviewer", Set.of(), found("one"), found("two")),
                report("security", Set.of(), found("three"))));
        first.posted(RUN, "url");

        var second = imported(first);
        assertEquals(List.of(1, 2, 3), second.earlier().stream().map(ReviewFinding::id).toList());
        // The reviewer says that 1 is fixed, does not mention 2, and judges a number that there is none of; 3 is not
        // theirs to judge.
        second.assess(List.of(report("reviewer", Set.of(1, 3, 42), found("four")), report("security", Set.of())));

        assertEquals(
                List.of("1 FIXED", "2 OPEN", "3 OPEN", "4 NEW"),
                second.findings().stream().map(f -> f.id() + " " + f.state()).toList());
        assertEquals(5, second.nextFindingId());
        second.posted(RUN, "url");

        var third = imported(second);
        assertEquals(List.of(2, 3, 4), third.earlier().stream().map(ReviewFinding::id).toList());
        assertEquals(5, third.firstFindingId());
    }

    @Test
    void theSameReportsGiveTheSameFindingsAndARepeatedTransitionRecordsNothing() {
        var review = imported(null);
        var reports = List.of(report("reviewer", Set.of(), found("one")));
        review.assess(reports);
        var findings = review.findings();
        review.assess(reports);
        assertEquals(findings, review.findings());

        assertFalse(review.imported(IMPORTED));
        assertTrue(review.posted(RUN, "url"));
        var events = review.getEvents().size();
        assertFalse(review.posted(RUN, "url"));
        assertFalse(review.postingFailed(RUN, "no"));
        assertFalse(review.withdraw());
        assertEquals(events, review.getEvents().size());
    }

    @Test
    void aWithdrawnReviewIsNeverImportedOrPosted() {
        var review = requested(null);
        assertTrue(review.withdraw());

        assertFalse(review.imported(IMPORTED));
        assertFalse(review.posted(RUN, "url"));
        assertFalse(review.hasEvents());
        assertTrue(review.state().ended());
    }

    @Test
    void anImportThatFailedCanBeRepeated() {
        var review = requested(null);
        review.importFailed("too large");
        assertEquals(ReviewState.FAILED, review.state());
        assertTrue(review.awaitsImport());

        assertTrue(review.imported(IMPORTED));
        assertEquals(ReviewState.IMPORTED, review.state());
    }

    private static PullRequestReview requested(PullRequestReview previous) {
        return PullRequestReview.request(
                new WorkItemId(UUID.randomUUID()), "demo", "acme/demo", 7, "url", previous, Instant.EPOCH);
    }

    private static PullRequestReview imported(PullRequestReview previous) {
        var review = requested(previous);
        review.imported(IMPORTED);
        return review;
    }

    private static PullRequestReview.RoleReport report(
            String role, Set<Integer> fixed, PullRequestReview.NewFinding... findings) {
        return new PullRequestReview.RoleReport(role, List.of(findings), fixed);
    }

    private static PullRequestReview.NewFinding found(String problem) {
        return new PullRequestReview.NewFinding("low", "c", "A", 1, problem, "");
    }
}
