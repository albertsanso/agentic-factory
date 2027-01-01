package dev.asf.issuetracking.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.issuetracking.core.domain.model.CommentKind;
import dev.asf.issuetracking.core.domain.model.RefusalReason;
import dev.asf.issuetracking.core.domain.model.TrackedIssue;
import dev.asf.issuetracking.core.domain.model.TrackedStatus;
import dev.asf.issuetracking.core.domain.model.TrackerAccount;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TrackedIssueTest {

    private static final TrackerAccount ACCOUNT = new TrackerAccount("ann-gh", 1);
    private static final WorkItemId WORK = new WorkItemId(new UUID(0, 1));

    private static TrackedIssue waiting() {
        return TrackedIssue.waiting("l", "demo", 1, ACCOUNT, Instant.EPOCH, "ann");
    }

    @Test
    void aWaitingLabelStartsIsRefusedOrIsWithdrawn() {
        var started = waiting();
        started.queue();
        started.start(WORK, List.of());
        assertEquals(TrackedStatus.STARTED, started.status());
        assertFalse(started.queued());
        assertTrue(started.isOpen());
        started.end();
        assertTrue(started.finished());
        assertFalse(started.isOpen());

        var refused = waiting();
        refused.refuse(RefusalReason.EDITED);
        refused.finish();
        assertTrue(refused.finished());

        var withdrawn = waiting();
        withdrawn.withdraw();
        assertEquals(TrackedStatus.WITHDRAWN, withdrawn.status());
    }

    @Test
    void noOtherWayIsOpen() {
        var issue = waiting();
        assertThrows(IllegalStateException.class, issue::end);
        assertThrows(IllegalStateException.class, issue::finish);
        issue.start(WORK, List.of());
        assertThrows(IllegalStateException.class, issue::withdraw);
        assertThrows(IllegalStateException.class, () -> issue.refuse(RefusalReason.EDITED));
    }

    @Test
    void aCommentIsStoredOncePerKindAndKeyAndRetriedLaterEachTime() {
        var issue = waiting();
        var comment = issue.add(CommentKind.QUESTION, "q1", "text");
        assertThrows(IllegalStateException.class, () -> issue.add(CommentKind.QUESTION, "q1", "text"));
        var now = Instant.EPOCH;

        issue.failed(comment.id(), now);
        assertFalse(comment.isDue(now.plusSeconds(14)));
        assertTrue(comment.isDue(now.plusSeconds(15)));
        for (var i = 0; i < 20; i++) {
            issue.failed(comment.id(), now);
        }
        assertEquals(now.plus(Duration.ofMinutes(5)), comment.nextAttempt());

        issue.sent(comment.id(), 5, "digest");
        assertTrue(comment.isDue(now));
        issue.drop(comment.id());
        assertEquals(1, issue.comments().size());
    }
}
