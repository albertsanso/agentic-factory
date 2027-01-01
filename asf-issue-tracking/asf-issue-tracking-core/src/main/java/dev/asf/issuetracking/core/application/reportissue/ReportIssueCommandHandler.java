package dev.asf.issuetracking.core.application.reportissue;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.governance.api.GateDecisions;
import dev.asf.issuetracking.core.IssueCommentText;
import dev.asf.issuetracking.core.IssueReport;
import dev.asf.issuetracking.core.IssueReport.Facts;
import dev.asf.issuetracking.core.IssueReport.Wanted;
import dev.asf.issuetracking.core.TrackerRefused;
import dev.asf.issuetracking.core.TrackerUnavailable;
import dev.asf.issuetracking.core.domain.model.TrackedIssue;
import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import dev.asf.issuetracking.core.domain.model.TrackedStatus;
import dev.asf.issuetracking.core.domain.model.TrackerComment;
import dev.asf.issuetracking.core.domain.port.IssueTracker;
import dev.asf.issuetracking.core.domain.port.TrackedIssueRepository;
import dev.asf.workmanagement.api.WorkItemApi;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Optional;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Posts and changes what differs from the state of now. Answers with the number of comments that could not be sent.
 */
public class ReportIssueCommandHandler extends DomainCommandHandler<ReportIssueCommand> {

    private final IssueTracker tracker;
    private final TrackedIssueRepository issues;
    private final WorkItemApi workItems;
    private final GateDecisions gates;
    private final ChangeDeliveryApi delivery;
    private final IssueCommentText text;
    private final Clock clock;

    public ReportIssueCommandHandler(
            IssueTracker tracker,
            TrackedIssueRepository issues,
            WorkItemApi workItems,
            GateDecisions gates,
            ChangeDeliveryApi delivery,
            IssueCommentText text,
            Clock clock) {
        this.tracker = tracker;
        this.issues = issues;
        this.workItems = workItems;
        this.gates = gates;
        this.delivery = delivery;
        this.text = text;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ReportIssueCommand command) {
        var found = issues.find(command.label()).filter(issue -> !issue.finished());
        if (found.isEmpty()) {
            return DomainCommandResponse.successResponse(0);
        }
        var issue = found.get();
        // What is said below is about this status: the other sweep can change it meanwhile.
        var status = issue.status();
        var facts = facts(issue);
        var complete = true;
        var failed = 0;
        if (!issue.silenced()) {
            for (var wanted : IssueReport.of(issue, facts)) {
                try {
                    complete &= bring(command.repository(), command.label(), wanted);
                } catch (TrackerUnavailable e) {
                    complete = false;
                    failed++;
                    break;
                } catch (TrackerRefused e) {
                    issues.update(command.label(), TrackedIssue::silence);
                    failed++;
                    break;
                }
            }
        }
        var silenced = issues.find(command.label()).orElseThrow().silenced();
        if (complete || silenced) {
            close(command.label(), status, facts);
        }
        return DomainCommandResponse.successResponse(failed);
    }

    private Facts facts(TrackedIssue issue) {
        if (issue.workItem() == null) {
            return Facts.NONE;
        }
        var work = workItems.find(issue.workItem());
        var gate = gates.openGate(issue.workItem()).filter(open -> open.subject() == GateDecisions.Subject.SPECIFICATION);
        return new Facts(work, gate, delivery.find(issue.workItem()));
    }

    /** Notes that nothing is left to say. A started issue stays open while its work does. */
    private void close(String label, TrackedStatus reported, Facts facts) {
        issues.update(label, issue -> {
            if (issue.status() != reported) {
                // The next look says what is true now.
                return;
            }
            if (issue.status() == TrackedStatus.REFUSED || issue.status() == TrackedStatus.WITHDRAWN) {
                issue.finish();
            } else if (issue.status() == TrackedStatus.STARTED && IssueReport.ended(facts)) {
                issue.end();
            }
        });
    }

    /** Whether the comment is as wanted now; false if it waits for a later attempt. */
    private boolean bring(TrackedRepository repository, String label, Wanted wanted) {
        var issue = issues.find(label).orElseThrow();
        var existing = issue.comment(wanted.kind(), wanted.key());
        var now = clock.instant();
        if (existing.isPresent() && !existing.get().isDue(now)) {
            return false;
        }
        var body = text.write(wanted.content());
        var digest = digestOf(body);
        TrackerComment comment;
        if (existing.isEmpty()) {
            // Stored first, so that a stop after posting leaves something to look for.
            var added = new TrackerComment[1];
            issues.update(label, row -> added[0] = row.add(wanted.kind(), wanted.key(), wanted.quoted()));
            comment = added[0];
        } else {
            comment = existing.get();
        }
        try {
            Long external = comment.externalId();
            if (external == null && existing.isPresent()) {
                var posted = tracker.findOwn(repository, issue.number(), comment.marker());
                if (posted.isPresent()) {
                    external = posted.get();
                    var found = external;
                    issues.update(label, row -> row.found(comment.id(), found));
                } else if (!current(wanted)) {
                    // Over before it was ever posted: nobody needs to hear of it.
                    issues.update(label, row -> row.drop(comment.id()));
                    return true;
                }
            }
            if (external == null) {
                external = tracker.post(repository, issue.number(), comment.marker() + "\n" + body);
                var sent = external;
                issues.update(label, row -> row.sent(comment.id(), sent, digest));
            } else if (!digest.equals(comment.digest())) {
                tracker.edit(repository, issue.number(), external, comment.marker() + "\n" + body);
                var sent = external;
                issues.update(label, row -> row.sent(comment.id(), sent, digest));
            }
        } catch (TrackerUnavailable e) {
            issues.update(label, row -> row.failed(comment.id(), now));
            throw e;
        }
        return true;
    }

    /** Whether it is still worth a new comment. */
    private static boolean current(Wanted wanted) {
        return switch (wanted.content()) {
            case dev.asf.issuetracking.core.CommentContent.Question question ->
                question.state() == dev.asf.issuetracking.core.CommentContent.QuestionState.OPEN
                        || question.state() == dev.asf.issuetracking.core.CommentContent.QuestionState.EDITED;
            case dev.asf.issuetracking.core.CommentContent.SpecificationNote note -> note.waits();
            default -> true;
        };
    }

    private static String digestOf(String body) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
