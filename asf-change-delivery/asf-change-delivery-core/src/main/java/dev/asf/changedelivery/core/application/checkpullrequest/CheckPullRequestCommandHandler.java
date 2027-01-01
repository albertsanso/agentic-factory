package dev.asf.changedelivery.core.application.checkpullrequest;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.changedelivery.core.domain.model.FeedbackKind;
import dev.asf.changedelivery.core.BuildJudge;
import dev.asf.changedelivery.core.ConflictResolution;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.FeedbackText;
import dev.asf.changedelivery.core.MergeReadiness;
import dev.asf.changedelivery.core.PullRequestDescription;
import dev.asf.changedelivery.core.domain.model.MergeHold;
import dev.asf.changedelivery.core.domain.model.MergeState;
import dev.asf.changedelivery.core.domain.port.SourceHost.MergeAnswer;
import dev.asf.governance.api.AutomaticMerges;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.changedelivery.core.domain.model.FeedbackRecord;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.SourceHost.Commit;
import dev.asf.changedelivery.core.domain.port.SourceHost.PullRequestState;
import dev.asf.changedelivery.core.domain.port.SourceHost.Review;
import dev.asf.changedelivery.core.domain.port.Workspace;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.projectworkflow.api.ProjectView;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemView;
import java.time.Duration;
import java.lang.System.Logger.Level;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Looks at one pull request, under the lock of its work item, in this order: merged, closed, then, if the work
 * item waits in review, the feedback that was not returned yet. A merge and a closing are recorded in any status;
 * feedback only for a pull request that is {@code OPEN}. Where there is none to return and the project allows it, the
 * look ends with merging the pull request, or with what is against that. Nothing the platform does or fails to do changes a work
 * item: an unavailable platform skips the check. After a merge it also records whether people changed the branch.
 */
public class CheckPullRequestCommandHandler extends DomainCommandHandler<CheckPullRequestCommand> {

    private static final System.Logger LOG = System.getLogger(CheckPullRequestCommandHandler.class.getName());

    private final ChangeSetRepository changeSets;
    private final DeliveryTargets targets;
    private final WorkItemApi workItems;
    private final RunApi runs;
    private final SourceHost host;
    private final Workspace workspace;
    private final Clock clock;
    private final int maxChars;
    private final BuildJudge judge;
    private final Projects projects;
    private final AutomaticMerges merges;

    /** A refusal of the platform is asked about again after this long, or once head or state changed. */
    private static final Duration REFUSAL_LASTS = Duration.ofHours(1);

    public CheckPullRequestCommandHandler(
            ChangeSetRepository changeSets,
            DeliveryTargets targets,
            WorkItemApi workItems,
            RunApi runs,
            SourceHost host,
            Workspace workspace,
            Clock clock,
            int maxChars,
            BuildJudge judge,
            Projects projects,
            AutomaticMerges merges) {
        this.changeSets = changeSets;
        this.targets = targets;
        this.workItems = workItems;
        this.runs = runs;
        this.host = host;
        this.workspace = workspace;
        this.clock = clock;
        this.maxChars = maxChars;
        this.judge = judge;
        this.projects = projects;
        this.merges = merges;
    }

    @Override
    public DomainCommandResponse handle(CheckPullRequestCommand command) {
        var id = command.workItemId();
        changeSets.exclusively(id, () -> {
            check(id);
            return null;
        });
        return DomainCommandResponse.successResponse(id);
    }

    private void check(WorkItemId id) {
        var changeSet = changeSets.find(id).orElse(null);
        if (changeSet == null || !changeSet.isFollowed()) {
            return;
        }
        var target = targets.find(changeSet.repository()).orElse(null);
        if (target == null) {
            return;
        }
        try {
            look(id, changeSet, target);
        } catch (RuntimeException e) {
            // Whatever the platform did, no work item changes because of it: the next check tries again.
            LOG.log(Level.WARNING, "Could not check the pull request of work item {0}: {1}", id, e.getMessage());
        }
    }

    private void look(WorkItemId id, ChangeSet changeSet, DeliveryTarget target) {
        var repository = target.github();
        var credential = host.credential(repository);
        var pullRequest = host.pullRequest(credential, repository, changeSet.number());
        var now = clock.instant();
        // In every followed status: a preview shows what the branch holds.
        changeSets.update(id, current -> current.saw(pullRequest.head()));
        if (pullRequest.merged()) {
            // Also if the answer to the request was lost: the platform says who merged.
            var automatic = pullRequest.mergedBy() != null && pullRequest.mergedBy().equalsIgnoreCase(host.ownLogin());
            changeSets.update(
                    id,
                    current -> current.merged(pullRequest.mergeCommit(), pullRequest.mergedBy(), automatic, now));
            // Only once the merge is recorded, as this may fail: then it stays unknown, and is not tried again.
            var commits = host.commits(credential, repository, changeSet.number());
            var committed = changedByPeople(credential, repository, commits, changeSet.follow().factoryCommits());
            changeSets.update(id, current -> current.mergedWith(committed));
            return;
        }
        if (!pullRequest.open()) {
            changeSets.update(id, current -> current.closed(now));
            return;
        }
        var workItem = workItems.find(id).orElse(null);
        if (changeSet.status() != ChangeSetStatus.OPEN || workItem == null || !workItem.inReview()) {
            // A round, or a pause that ended it: feedback stays on the platform until the next push.
            changeSets.update(id, current -> current.checked(now));
            return;
        }
        if (!collect(id, changeSet, target, credential, pullRequest)) {
            merge(id, workItem, target, credential, pullRequest);
        }
    }

    /**
     * Merges the pull request if the platform's side and governance have nothing against it, and stores what is
     * against it otherwise. Governance is asked last, right before the request. Nothing here blocks a work item.
     */
    private void merge(
            WorkItemId id,
            WorkItemView workItem,
            DeliveryTarget target,
            Credential credential,
            PullRequestState pullRequest) {
        var changeSet = changeSets.find(id).orElseThrow();
        var allows = projects.find(workItem.project())
                .map(ProjectView::automaticMerge)
                .isPresent();
        if (!allows) {
            if (changeSet.merging().outlook() != null) {
                changeSets.update(id, current -> current.outlook(null));
            }
            return;
        }
        var repository = target.github();
        var number = changeSet.number();
        var follow = changeSet.follow();
        var build = judge.judge(credential, target, pullRequest.head(), SourceHost.LogSize.FEEDBACK, false);
        var holds = new ArrayList<>(MergeReadiness.holds(
                target.checks(),
                pullRequest,
                follow.deliveredHead(),
                follow.authors(),
                host.reviews(credential, repository, number),
                build));
        var now = clock.instant();
        var previous = changeSet.merging().outlook();
        var refused = previous == null ? null : previous.refusal();
        if (refused != null
                && refused.head().equals(pullRequest.head())
                && refused.state().equals(pullRequest.mergeableState())
                && now.isBefore(refused.at().plus(REFUSAL_LASTS))) {
            holds.add(new MergeHold("REFUSED", refused.reason()));
        } else {
            refused = null;
        }
        var decision = merges.decide(id, changeSet.runId(), changeSet.digest());
        decision.reasons().forEach(reason -> holds.add(new MergeHold(reason.code(), reason.detail())));
        if (!holds.isEmpty()) {
            store(id, holds, refused);
            return;
        }
        var grounds = new MergeState.Grounds(
                pullRequest.head(), decision.tier(), decision.policyVersion(), target.checks(), now);
        // Stored before the request, so that a merge whose answer is lost is recorded with what it rested on.
        if (!changeSets.update(id, current -> current.asking(grounds), () -> {})) {
            return;
        }
        var titled = PullRequestDescription.titled(workItem.description(), workItem.issue());
        var answer = host.merge(
                credential,
                repository,
                number,
                pullRequest.head(),
                target.mergeMethod(),
                PullRequestDescription.title(titled, id) + " (#" + number + ")",
                "ASF-Work-Item: " + id);
        switch (answer) {
            case MergeAnswer.Merged merged -> {
                changeSets.update(id, current -> current.merged(merged.commit(), host.ownLogin(), true, now));
                // The head was the delivered change, so nobody else is in it.
                changeSets.update(id, current -> current.mergedWith(false));
            }
            case MergeAnswer.HeadMoved _ ->
                store(id, List.of(new MergeHold(
                        "HEAD_MOVED", "The branch is not at the commit that the factory verified", true)), null);
            case MergeAnswer.Refused(var reason) ->
                store(
                        id,
                        List.of(new MergeHold("REFUSED", reason)),
                        new MergeState.Refusal(pullRequest.head(), pullRequest.mergeableState(), now, reason));
        }
    }

    private void store(WorkItemId id, List<MergeHold> holds, MergeState.Refusal refusal) {
        var standing = holds.stream().allMatch(MergeHold::waiting)
                ? MergeState.Standing.WAITING
                : MergeState.Standing.HELD;
        changeSets.update(id, current -> current.outlook(new MergeState.Outlook(standing, holds, refusal)));
    }

    /** Whether people committed, or altered the change in a merge commit. Throws if a merge cannot be compared. */
    private boolean changedByPeople(
            Credential credential, String repository, List<Commit> commits, Set<String> factoryCommits) {
        var ofPeople = commits.stream()
                .filter(commit -> !factoryCommits.contains(commit.sha()))
                .toList();
        if (ofPeople.stream().anyMatch(commit -> !commit.merge())) {
            return true;
        }
        var branch = commits.stream().map(Commit::sha).collect(Collectors.toSet());
        return ofPeople.stream().anyMatch(merge -> !keepsTheChange(credential, repository, merge, branch));
    }

    /** Whether {@code merge} only brings the base branch into the branch, whose commits are {@code branch}. */
    private boolean keepsTheChange(Credential credential, String repository, Commit merge, Set<String> branch) {
        var parents = merge.parents();
        // The commits of a pull request are those that its base branch does not have.
        if (parents.size() != 2 || branch.contains(parents.get(0)) == branch.contains(parents.get(1))) {
            throw new IllegalStateException(
                    "The merge commit " + merge.sha() + " does not merge the base branch into the branch");
        }
        var ours = parents.get(branch.contains(parents.get(0)) ? 0 : 1);
        var theirs = parents.get(branch.contains(parents.get(0)) ? 1 : 0);
        var mergeBase = host.mergeBase(credential, repository, theirs, ours);
        return ConflictResolution.keepsTheChange(
                workspace.redoMerge(credential, repository, ours, theirs, mergeBase, merge.sha()));
    }

    /** Returns whether anything was found to return to the agents. */
    private boolean collect(
            WorkItemId id,
            ChangeSet changeSet,
            DeliveryTarget target,
            Credential credential,
            PullRequestState pullRequest) {
        var repository = target.github();
        var number = changeSet.number();
        var follow = changeSet.follow();
        var now = clock.instant();

        var reviews = reviews(credential, repository, number, follow.lastReviewId());
        var build = failedBuild(credential, target, pullRequest.head(), follow.lastChecksHead());
        var failed = build.failed();
        final boolean conflict = "dirty".equals(pullRequest.mergeableState());
        var baseHead = conflict ? host.branchHead(credential, repository, pullRequest.baseBranch()) : null;
        final boolean newConflict = conflict && !baseHead.equals(follow.lastConflictBase());
        if (reviews.isEmpty() && failed.isEmpty() && !newConflict) {
            changeSets.update(id, current -> current.checked(now));
            return false;
        }

        var head = pullRequest.head();
        var commits = host.commits(credential, repository, number);
        var people = people(commits, follow.factoryCommits());
        var base = baseHead != null ? baseHead : host.branchHead(credential, repository, pullRequest.baseBranch());
        var mergeBase = host.mergeBase(credential, repository, base, head);
        var imported = workspace.importBranch(credential, repository, head, base, mergeBase, conflict);

        var text = FeedbackText.compose(
                reviews, failed, build.repeated(), conflict ? imported.conflictFiles() : null,
                pullRequest.baseBranch(), maxChars);
        var kinds = new ArrayList<FeedbackKind>();
        if (!reviews.isEmpty()) {
            kinds.add(FeedbackKind.REVIEW);
        }
        if (!failed.isEmpty()) {
            kinds.add(FeedbackKind.CHECKS);
        }
        if (conflict) {
            kinds.add(FeedbackKind.CONFLICT);
        }
        // A review is the word of a person, and a conflict is no defect of the agents.
        var countsAsRound = !failed.isEmpty() && reviews.isEmpty();
        var returned = new FeedbackRecord(UUID.randomUUID(), kinds, now, text, countsAsRound);
        long reviewId = reviews.stream().mapToLong(Review::id).max().orElse(0);
        var checksHead = failed.isEmpty() ? null : head;
        var conflictBase = newConflict ? base : null;
        var change = new CodeChange(imported.baseCommit(), imported.patch(), imported.threeWay());
        changeSets.update(
                id,
                current -> {
                    var applied = current.feedbackReturned(
                            returned, head, imported.baseCommit(), conflict, people, reviewId, checksHead, conflictBase);
                    if (applied) {
                        current.checked(now);
                    }
                    return applied;
                },
                // One transaction: the starting point of the round and the event that starts it come together.
                () -> runs.importChange(id, returned.id(), change));
        return true;
    }

    /** Requests for changes that were not returned yet, by someone who may write, and not withdrawn since. */
    private List<Review> reviews(Credential credential, String repository, int number, long lastReviewId) {
        var all = host.reviews(credential, repository, number);
        // A reviewer who approved, or whose review was dismissed, after requesting changes withdrew the request.
        var withdrawn = new HashMap<String, Long>();
        for (var review : all) {
            if ("APPROVED".equals(review.state()) || "DISMISSED".equals(review.state())) {
                withdrawn.merge(review.login(), review.id(), Math::max);
            }
        }
        var permissions = new HashMap<String, Boolean>();
        var requested = new ArrayList<Review>();
        for (var review : all) {
            if (!"CHANGES_REQUESTED".equals(review.state())
                    || review.id() <= lastReviewId
                    || review.login() == null
                    || review.login().endsWith("[bot]")
                    || withdrawn.getOrDefault(review.login(), 0L) > review.id()) {
                continue;
            }
            if (permissions.computeIfAbsent(
                    review.login(), login -> host.canWrite(credential, repository, login))) {
                requested.add(review);
            }
        }
        return requested;
    }

    /**
     * The failed checks to return: all of the head have finished, the build is broken, which a repetition may have
     * to show first, and this head was not returned yet. A flaky failure returns nothing.
     */
    private BuildJudge.Judgement failedBuild(
            Credential credential, DeliveryTarget target, String head, String lastChecksHead) {
        var nothing = new BuildJudge.Judgement(BuildJudge.Outcome.UNDECIDED, List.of(), false);
        if (head.equals(lastChecksHead)) {
            return nothing;
        }
        var judged = judge.judge(credential, target, head, SourceHost.LogSize.FEEDBACK, false);
        return judged.outcome() == BuildJudge.Outcome.BROKEN ? judged : nothing;
    }

    /** Authors and committers of the commits that people pushed, by login or, without one, by name. */
    private static Set<String> people(List<Commit> commits, Set<String> factoryCommits) {
        var people = new LinkedHashSet<String>();
        for (var commit : commits) {
            if (factoryCommits.contains(commit.sha())) {
                continue;
            }
            add(people, commit.authorLogin(), commit.authorName());
            // The platform itself commits for people who edit on its web site.
            if (!"web-flow".equals(commit.committerLogin())) {
                add(people, commit.committerLogin(), commit.committerName());
            }
        }
        return people;
    }

    private static void add(Set<String> people, String login, String name) {
        if (login != null && !login.isBlank()) {
            people.add(login);
        } else if (name != null && !name.isBlank()) {
            people.add(name);
        }
    }
}
