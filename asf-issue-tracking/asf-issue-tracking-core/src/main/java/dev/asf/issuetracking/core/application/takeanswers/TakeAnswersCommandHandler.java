package dev.asf.issuetracking.core.application.takeanswers;

import dev.asf.issuetracking.core.TrackerRefused;
import dev.asf.issuetracking.core.domain.model.CommentKind;
import dev.asf.issuetracking.core.domain.model.TrackedIssue;
import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import dev.asf.issuetracking.core.domain.model.TrackedStatus;
import dev.asf.issuetracking.core.domain.model.TrackerComment;
import dev.asf.issuetracking.core.domain.port.IssueTracker;
import dev.asf.issuetracking.core.domain.port.IssueTracker.IssueComment;
import dev.asf.issuetracking.core.domain.port.TrackedIssueRepository;
import dev.asf.issuetracking.core.domain.port.TrackerAccounts;
import dev.asf.workmanagement.api.IntentIntake;
import dev.asf.workmanagement.api.WorkItemApi;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * A comment answers a question if the account that set the label wrote it after the question, nobody edited it, and
 * the account still belongs to the same user of the factory.
 */
public class TakeAnswersCommandHandler extends DomainCommandHandler<TakeAnswersCommand> {

    private final IssueTracker tracker;
    private final TrackedIssueRepository issues;
    private final TrackerAccounts accounts;
    private final IntentIntake intake;
    private final WorkItemApi workItems;

    public TakeAnswersCommandHandler(
            IssueTracker tracker,
            TrackedIssueRepository issues,
            TrackerAccounts accounts,
            IntentIntake intake,
            WorkItemApi workItems) {
        this.tracker = tracker;
        this.issues = issues;
        this.accounts = accounts;
        this.intake = intake;
        this.workItems = workItems;
    }

    @Override
    public DomainCommandResponse handle(TakeAnswersCommand command) {
        var repository = command.repository();
        for (var row : issues.findOpen(repository.name())) {
            if (row.status() != TrackedStatus.STARTED || row.silenced()) {
                continue;
            }
            var question = workItems.find(row.workItem()).map(work -> work.question()).orElse(null);
            if (question == null) {
                continue;
            }
            row.comment(CommentKind.QUESTION, question)
                    .filter(comment -> comment.isPosted() && !comment.isAnswered())
                    .ifPresent(comment -> {
                        try {
                            take(repository, row, comment);
                        } catch (TrackerRefused e) {
                            // Deleted or moved: nothing more is read there or posted, and the others go on.
                            issues.update(row.label(), TrackedIssue::silence);
                        }
                    });
        }
        return DomainCommandResponse.successResponse(null);
    }

    private void take(TrackedRepository repository, TrackedIssue row, TrackerComment question) {
        var after = Math.max(question.externalId(), question.ignoredUpTo());
        var theirs = tracker.commentsAfter(repository, row.number(), after).stream()
                .filter(comment -> !comment.own() && comment.author().id() == row.account().id())
                .filter(comment -> accounts.userOf(comment.author().login())
                        .filter(row.user()::equals)
                        .isPresent())
                .toList();
        var answer = theirs.stream()
                .filter(comment -> !comment.edited())
                .map(IssueComment::body)
                .filter(body -> !body.isBlank())
                .collect(Collectors.joining("\n\n"));
        if (answer.isEmpty()) {
            theirs.stream()
                    .filter(IssueComment::edited)
                    .mapToLong(IssueComment::id)
                    .max()
                    .ifPresent(upTo -> issues.update(row.label(), found -> found.ignoreEdited(question.id(), upTo)));
            return;
        }
        if (intake.answer(row.workItem(), row.user(), question.key(), answer) == IntentIntake.Answered.TAKEN) {
            issues.update(row.label(), found -> found.answered(question.id()));
        }
    }
}
