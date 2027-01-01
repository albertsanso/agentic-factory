package dev.asf.issuetracking.core.application.lookatissues;

import dev.asf.issuetracking.core.IssueRound;
import dev.asf.issuetracking.core.TrackerRefused;
import dev.asf.issuetracking.core.domain.model.RefusalReason;
import dev.asf.issuetracking.core.domain.model.TrackedIssue;
import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import dev.asf.issuetracking.core.domain.model.TrackedStatus;
import dev.asf.issuetracking.core.domain.port.IssueTracker;
import dev.asf.issuetracking.core.domain.port.IssueTracker.Issue;
import dev.asf.issuetracking.core.domain.port.IssueTracker.ListedIssue;
import dev.asf.issuetracking.core.domain.port.TrackedIssueRepository;
import dev.asf.issuetracking.core.domain.port.TrackedIssueRepository.Look;
import dev.asf.issuetracking.core.domain.port.TrackerAccounts;
import dev.asf.workmanagement.api.IntentIntake;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class LookAtIssuesCommandHandler extends DomainCommandHandler<LookAtIssuesCommand> {

    private final IssueTracker tracker;
    private final TrackedIssueRepository issues;
    private final TrackerAccounts accounts;
    private final IntentIntake intake;
    private final WorkItemApi workItems;
    private final Clock clock;

    public LookAtIssuesCommandHandler(
            IssueTracker tracker,
            TrackedIssueRepository issues,
            TrackerAccounts accounts,
            IntentIntake intake,
            WorkItemApi workItems,
            Clock clock) {
        this.tracker = tracker;
        this.issues = issues;
        this.accounts = accounts;
        this.intake = intake;
        this.workItems = workItems;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(LookAtIssuesCommand command) {
        var repository = command.repository();
        // Before the list: a label that is set while it is read counts.
        var first = issues.firstLook(new Look(repository.name(), repository.label()), clock.instant());
        var listed = tracker.labelled(repository);
        withdrawThoseNotListed(repository, listed.stream().map(ListedIssue::number).collect(Collectors.toSet()));
        var refused = new ArrayList<RefusalReason>();
        for (var entry : listed) {
            try {
                tracker.read(repository, entry).ifPresent(issue -> takeUp(repository, issue, first, refused));
            } catch (TrackerRefused e) {
                // Gone since it was listed.
            }
        }
        var started = startWaiting(repository, refused);
        return DomainCommandResponse.successResponse(new IssueRound(started, refused));
    }

    /** Their label was removed, or they were closed. */
    private void withdrawThoseNotListed(TrackedRepository repository, Set<Integer> listed) {
        for (var row : issues.findOpen(repository.name())) {
            if (row.status() == TrackedStatus.WAITING && !listed.contains(row.number())) {
                issues.update(row.label(), TrackedIssue::withdraw);
            }
        }
    }

    private void takeUp(
            TrackedRepository repository, Issue issue, Instant first, List<RefusalReason> refused) {
        var label = issue.label();
        if (label == null || !label.at().isAfter(first) || issues.find(label.id()).isPresent()) {
            return;
        }
        var open = issues.findOpen(repository.name(), issue.number());
        if (open.isPresent() && open.get().status() == TrackedStatus.STARTED) {
            // Work that has ended is noted soon; until then the label waits to be seen again.
            if (!ended(open.get())) {
                issues.create(TrackedIssue.ignored(
                        label.id(), repository.name(), issue.number(), label.by(), label.at()));
            }
            return;
        }
        open.ifPresent(replaced -> issues.update(replaced.label(), TrackedIssue::withdraw));
        var user = accounts.userOf(label.by().login());
        if (user.isPresent()) {
            issues.create(TrackedIssue.waiting(
                    label.id(), repository.name(), issue.number(), label.by(), label.at(), user.get()));
        } else if (issues.create(TrackedIssue.refused(
                label.id(), repository.name(), issue.number(), label.by(), label.at(), RefusalReason.NOT_ALLOWED))) {
            refused.add(RefusalReason.NOT_ALLOWED);
        }
    }

    private boolean ended(TrackedIssue row) {
        var status = workItems.find(row.workItem()).map(work -> work.status()).orElse(null);
        return status == null || status == WorkItemStatus.DONE || status == WorkItemStatus.CANCELLED;
    }

    /** Whether the work counts against the limit: blocked work waits for people and does not. */
    private boolean running(TrackedIssue row) {
        return row.status() == TrackedStatus.STARTED
                && !ended(row)
                && workItems.find(row.workItem()).orElseThrow().status() != WorkItemStatus.BLOCKED;
    }

    /** Returns how much work it started. */
    private int startWaiting(TrackedRepository repository, List<RefusalReason> refused) {
        var open = issues.findOpen(repository.name());
        var running = open.stream().filter(this::running).count();
        var waiting = open.stream()
                .filter(row -> row.status() == TrackedStatus.WAITING)
                .sorted(Comparator.comparing(TrackedIssue::labelledAt))
                .toList();
        var count = 0;
        for (var row : waiting) {
            // Started before, and the factory stopped before it noted that: nothing is checked again.
            var started = intake.started(row.label());
            if (started.isPresent()) {
                issues.update(row.label(), found -> found.start(started.get(), List.of()));
                running++;
                count++;
                continue;
            }
            if (running >= repository.maxOpen()) {
                if (!row.queued()) {
                    issues.update(row.label(), TrackedIssue::queue);
                }
                continue;
            }
            var outcome = start(repository, row);
            if (outcome.isEmpty()) {
                return count;
            }
            if (outcome.get()) {
                running++;
                count++;
            } else {
                issues.find(row.label()).map(TrackedIssue::refusal).ifPresent(refused::add);
            }
        }
        return count;
    }

    /** Whether it started; empty if nothing can start at the moment. */
    private Optional<Boolean> start(TrackedRepository repository, TrackedIssue row) {
        Optional<Issue> read;
        try {
            read = tracker.readNow(repository, row.number()).filter(issue -> issue.open() && issue.labelled());
        } catch (TrackerRefused e) {
            read = Optional.empty();
        }
        // Set again: the new setting is taken up at the next look.
        if (read.isEmpty() || read.get().label() == null || !read.get().label().id().equals(row.label())) {
            issues.update(row.label(), TrackedIssue::withdraw);
            return Optional.of(false);
        }
        var issue = read.get();
        // The requester vouched for the text as it was when they set the label.
        if (issue.changedAt() != null && issue.changedAt().isAfter(row.labelledAt())) {
            issues.update(row.label(), found -> found.refuse(RefusalReason.EDITED));
            return Optional.of(false);
        }
        var submitted = intake.submit(new IntentIntake.IssueIntent(
                row.label(),
                row.user(),
                repository.name(),
                issue.title(),
                issue.description(),
                issue.url(),
                issue.number(),
                row.account().login(),
                row.labelledAt()));
        if (submitted.refusal() != null) {
            return switch (submitted.refusal()) {
                case NOT_ALLOWED -> {
                    issues.update(row.label(), found -> found.refuse(RefusalReason.NOT_ALLOWED));
                    yield Optional.of(false);
                }
                case ITERATION_REQUIRED -> {
                    issues.update(row.label(), found -> found.refuse(RefusalReason.ITERATION_REQUIRED));
                    yield Optional.of(false);
                }
                case UNAVAILABLE -> Optional.empty();
            };
        }
        var workItem = submitted.workItem();
        var similar = intake
                .similar(row.user(), repository.name(), issue.title() + "\n\n" + issue.description())
                .stream()
                .filter(other -> !other.equals(workItem))
                .toList();
        issues.update(row.label(), found -> found.start(workItem, similar));
        return Optional.of(true);
    }
}
