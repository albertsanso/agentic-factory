package dev.asf.issuetracking.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.issuetracking.core.CommentContent.ProgressNote;
import dev.asf.issuetracking.core.domain.model.CommentKind;
import dev.asf.issuetracking.core.domain.model.RefusalReason;
import dev.asf.issuetracking.core.domain.model.TrackedIssue;
import dev.asf.issuetracking.core.domain.model.TrackerAccount;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Which comments there are in which state. */
class IssueReportTableTest {

    private static final WorkItemId WORK = new WorkItemId(new UUID(0, 1));

    private static TrackedIssue issue() {
        return TrackedIssue.waiting("l", "demo", 1, new TrackerAccount("ann", 1), Instant.EPOCH, "ann");
    }

    private static List<IssueReport.Wanted> report(WorkItemStatus status, String question) {
        var issue = issue();
        issue.start(WORK, List.of());
        var work = new WorkItemView(
                WORK, "demo", "default", "Do it", status, "implement", question == null ? null : "Why?", List.of(), 0,
                new WorkflowRef("simple", "2.0.0"), "ann", false, false, null, null, question);
        return IssueReport.of(issue, new IssueReport.Facts(Optional.of(work), Optional.empty(), Optional.empty()));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "RECEIVED | | PROGRESS",
        "IN_PROGRESS | | PROGRESS",
        "BLOCKED | q | PROGRESS,QUESTION",
        "BLOCKED | | PROGRESS",
        "PAUSED | | PROGRESS",
        "AWAITING_APPROVAL | | PROGRESS",
        "DELIVERING | | PROGRESS",
        "IN_REVIEW | | PROGRESS",
        "DONE | | PROGRESS,END",
        "CANCELLED | | PROGRESS,END"
    })
    void startedWorkHasTheCommentsOfItsState(WorkItemStatus status, String question, String kinds) {
        assertEquals(
                kinds,
                String.join(",", report(status, question).stream().map(wanted -> wanted.kind().name()).toList()));
    }

    @Test
    void workThatWaitsWithoutBeingQueuedOrWithdrawnBeforeItSaidSoHasNoComment() {
        assertEquals(List.of(), IssueReport.of(issue(), IssueReport.Facts.NONE));
        var withdrawn = issue();
        withdrawn.withdraw();
        assertEquals(List.of(), IssueReport.of(withdrawn, IssueReport.Facts.NONE));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "NOT_ALLOWED | your account may not start work here",
        "ITERATION_REQUIRED | https://factory.example/portal/new",
        "EDITED | set it again"
    })
    void everyRefusalSaysWhatItMeans(RefusalReason reason, String said) {
        var refused = issue();
        refused.refuse(reason);

        var wanted = IssueReport.of(refused, IssueReport.Facts.NONE);

        assertEquals(CommentKind.PROGRESS, wanted.getFirst().kind());
        var written = new IssueCommentText(new PortalAddress("https://factory.example"))
                .write((ProgressNote) wanted.getFirst().content());
        assertTrue(written.contains(said), written);
        assertTrue(!written.contains("@"), written);
    }
}
