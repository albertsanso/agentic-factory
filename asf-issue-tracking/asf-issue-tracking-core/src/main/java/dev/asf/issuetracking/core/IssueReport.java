package dev.asf.issuetracking.core;

import dev.asf.changedelivery.api.DeliveryStatus;
import dev.asf.changedelivery.api.PullRequestView;
import dev.asf.governance.api.GateDecisions;
import dev.asf.issuetracking.core.CommentContent.Progress;
import dev.asf.issuetracking.core.CommentContent.QuestionState;
import dev.asf.issuetracking.core.domain.model.CommentKind;
import dev.asf.issuetracking.core.domain.model.TrackedIssue;
import dev.asf.issuetracking.core.domain.model.TrackedStatus;
import dev.asf.issuetracking.core.domain.model.TrackerComment;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Which comments an issue should have, computed from the state of now, whatever was missed before. A message that
 * should be seen once, such as that the pull request opened, is left out when its comment is there.
 */
public final class IssueReport {

    /** {@code quoted} is stored with a new comment. */
    public record Wanted(CommentKind kind, String key, String quoted, CommentContent content) {}

    /**
     * {@code work} is that of a started issue, {@code gate} its open gate about a specification, and
     * {@code pullRequest} its delivery.
     */
    public record Facts(
            Optional<WorkItemView> work,
            Optional<GateDecisions.Gate> gate,
            Optional<PullRequestView> pullRequest) {

        public static final Facts NONE = new Facts(Optional.empty(), Optional.empty(), Optional.empty());
    }

    private IssueReport() {}

    public static boolean ended(Facts facts) {
        return facts.work()
                .map(work -> work.status() == WorkItemStatus.DONE || work.status() == WorkItemStatus.CANCELLED)
                .orElse(false);
    }

    public static List<Wanted> of(TrackedIssue issue, Facts facts) {
        var wanted = new ArrayList<Wanted>();
        progress(issue, facts).ifPresent(wanted::add);
        if (issue.status() == TrackedStatus.STARTED && facts.work().isPresent()) {
            var work = facts.work().get();
            var requester = issue.account().login();
            questions(issue, work, requester, wanted);
            specifications(issue, work, facts, requester, wanted);
            var merged = facts.pullRequest().map(pr -> pr.status() == DeliveryStatus.MERGED).orElse(false);
            facts.pullRequest()
                    .filter(pr -> pr.url() != null
                            && (pr.status() == DeliveryStatus.OPEN || pr.status() == DeliveryStatus.REVISING))
                    .filter(pr -> !posted(issue, CommentKind.PULL_REQUEST, ""))
                    .ifPresent(pr -> wanted.add(new Wanted(
                            CommentKind.PULL_REQUEST, "", null, new CommentContent.PullRequestNote(pr.url()))));
            var cancelled = work.status() == WorkItemStatus.CANCELLED;
            if ((cancelled || work.status() == WorkItemStatus.DONE && !merged)
                    && !posted(issue, CommentKind.END, "")) {
                wanted.add(new Wanted(CommentKind.END, "", null, new CommentContent.End(work.id(), cancelled)));
            }
        }
        return wanted;
    }

    private static boolean posted(TrackedIssue issue, CommentKind kind, String key) {
        return issue.comment(kind, key).map(TrackerComment::isPosted).orElse(false);
    }

    private static Optional<Wanted> progress(TrackedIssue issue, Facts facts) {
        var note = switch (issue.status()) {
            case WAITING -> issue.queued()
                    ? new CommentContent.ProgressNote(Progress.WAITS, null, null, null, null, List.of())
                    : null;
            case REFUSED -> new CommentContent.ProgressNote(
                    Progress.REFUSED, issue.refusal(), null, null, null, List.of());
            // Said only where the issue already says that the work waits.
            case WITHDRAWN -> issue.comment(CommentKind.PROGRESS, "").isPresent()
                    ? new CommentContent.ProgressNote(Progress.WITHDRAWN, null, null, null, null, List.of())
                    : null;
            case STARTED, ENDED -> facts.work()
                    .map(work -> new CommentContent.ProgressNote(
                            progressOf(work.status(), facts),
                            null,
                            work.id(),
                            work.stage(),
                            facts.pullRequest().map(PullRequestView::url).orElse(null),
                            issue.similar()))
                    .orElse(null);
        };
        return Optional.ofNullable(note)
                .map(content -> new Wanted(CommentKind.PROGRESS, "", null, content));
    }

    private static Progress progressOf(WorkItemStatus status, Facts facts) {
        return switch (status) {
            case RECEIVED -> Progress.STARTING;
            case IN_PROGRESS -> Progress.WORKING;
            case BLOCKED -> Progress.BLOCKED;
            case PAUSED -> Progress.PAUSED;
            case AWAITING_APPROVAL -> Progress.AWAITS_APPROVAL;
            case DELIVERING -> Progress.DELIVERING;
            case IN_REVIEW -> Progress.IN_REVIEW;
            case DONE -> facts.pullRequest().map(pr -> pr.status() == DeliveryStatus.MERGED).orElse(false)
                    ? Progress.MERGED
                    : Progress.DONE;
            case CANCELLED -> Progress.CANCELLED;
        };
    }

    private static void questions(TrackedIssue issue, WorkItemView work, String requester, List<Wanted> wanted) {
        var open = work.question();
        for (var comment : issue.comments()) {
            if (comment.kind() != CommentKind.QUESTION) {
                continue;
            }
            var state = comment.key().equals(open) && !comment.isAnswered()
                    ? comment.edited() ? QuestionState.EDITED : QuestionState.OPEN
                    : comment.isAnswered() ? QuestionState.ANSWERED : QuestionState.CLOSED;
            wanted.add(new Wanted(
                    CommentKind.QUESTION,
                    comment.key(),
                    comment.quoted(),
                    new CommentContent.Question(requester, work.id(), comment.quoted(), state)));
        }
        if (open != null && issue.comment(CommentKind.QUESTION, open).isEmpty()) {
            wanted.add(new Wanted(
                    CommentKind.QUESTION,
                    open,
                    work.blockedReason(),
                    new CommentContent.Question(requester, work.id(), work.blockedReason(), QuestionState.OPEN)));
        }
    }

    private static void specifications(
            TrackedIssue issue, WorkItemView work, Facts facts, String requester, List<Wanted> wanted) {
        var open = facts.gate().map(gate -> gate.id().toString()).orElse(null);
        for (var comment : issue.comments()) {
            if (comment.kind() == CommentKind.SPECIFICATION) {
                wanted.add(new Wanted(
                        CommentKind.SPECIFICATION,
                        comment.key(),
                        null,
                        new CommentContent.SpecificationNote(requester, work.id(), comment.key().equals(open))));
            }
        }
        if (open != null && issue.comment(CommentKind.SPECIFICATION, open).isEmpty()) {
            wanted.add(new Wanted(
                    CommentKind.SPECIFICATION,
                    open,
                    null,
                    new CommentContent.SpecificationNote(requester, work.id(), true)));
        }
    }
}
