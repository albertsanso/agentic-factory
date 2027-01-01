package dev.asf.issuetracking.core;

import dev.asf.issuetracking.core.domain.model.RefusalReason;
import dev.asf.platform.kernel.WorkItemId;
import java.util.List;

/** What a comment says, in typed fields. Only a question holds words that the factory did not write. */
public sealed interface CommentContent {

    enum Progress {
        WAITS,
        REFUSED,
        WITHDRAWN,
        STARTING,
        WORKING,
        BLOCKED,
        PAUSED,
        AWAITS_APPROVAL,
        DELIVERING,
        IN_REVIEW,
        MERGED,
        DONE,
        CANCELLED
    }

    /** {@code workItem}, {@code stage}, {@code pullRequest} and {@code refusal} are null where there is none. */
    record ProgressNote(
            Progress progress,
            RefusalReason refusal,
            WorkItemId workItem,
            String stage,
            String pullRequest,
            List<WorkItemId> similar)
            implements CommentContent {}

    enum QuestionState {
        OPEN,
        /** Open, and the last answer was edited, so it was not taken. */
        EDITED,
        ANSWERED,
        CLOSED
    }

    record Question(String requester, WorkItemId workItem, String question, QuestionState state)
            implements CommentContent {}

    record SpecificationNote(String requester, WorkItemId workItem, boolean waits) implements CommentContent {}

    record PullRequestNote(String url) implements CommentContent {}

    /** The work ended without a merge. */
    record End(WorkItemId workItem, boolean cancelled) implements CommentContent {}
}
