package dev.asf.changedelivery.core.application.deliverchange;

import dev.asf.governance.api.AutomaticMerges;
import dev.asf.governance.api.MergeReason;
import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.FactoryAddress;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.Withdrawal;
import dev.asf.changedelivery.core.PullRequestDescription;
import dev.asf.changedelivery.core.DiagnosisPosting;
import dev.asf.changedelivery.core.ReviewPosting;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.model.ChangeSetStatus;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.Credential;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import dev.asf.changedelivery.core.domain.port.Workspace;
import dev.asf.governance.api.GateRecord;
import dev.asf.governance.api.GateRecords;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.quality.api.VerificationRecords;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicBoolean;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Pushes the change of a work item to its branch and opens its pull request. Every step can repeat: the commit is
 * the same each time, the push only replaces its own branch, and a pull request that exists is adopted. A failure
 * that repeating cannot fix is recorded as {@code FAILED}; any other exception leaves the event to be retried.
 */
public class DeliverChangeCommandHandler extends DomainCommandHandler<DeliverChangeCommand> {

    private static final System.Logger LOG = System.getLogger(DeliverChangeCommandHandler.class.getName());

    private final ChangeSetRepository changeSets;
    private final DeliveryTargets targets;
    private final WorkItemApi workItems;
    private final StageResults stageResults;
    private final GateRecords gateRecords;
    private final VerificationRecords verifications;
    private final SourceHost host;
    private final Workspace workspace;
    private final Clock clock;
    private final FactoryAddress factory;
    private final ReviewPosting reviews;

    private final AutomaticMerges merges;

    public DeliverChangeCommandHandler(
            ChangeSetRepository changeSets,
            DeliveryTargets targets,
            WorkItemApi workItems,
            StageResults stageResults,
            GateRecords gateRecords,
            VerificationRecords verifications,
            SourceHost host,
            Workspace workspace,
            Clock clock,
            FactoryAddress factory,
            ReviewPosting reviews,
            AutomaticMerges merges) {
        this.merges = merges;
        this.changeSets = changeSets;
        this.targets = targets;
        this.workItems = workItems;
        this.stageResults = stageResults;
        this.gateRecords = gateRecords;
        this.verifications = verifications;
        this.host = host;
        this.workspace = workspace;
        this.clock = clock;
        this.factory = factory;
        this.reviews = reviews;
    }

    private DiagnosisPosting diagnoses;

    /** With the diagnoses of failed builds, which this posts where a change would be delivered. */
    public DeliverChangeCommandHandler posting(DiagnosisPosting posting) {
        this.diagnoses = posting;
        return this;
    }

    @Override
    public DomainCommandResponse handle(DeliverChangeCommand command) {
        var id = command.workItemId();
        var workItem = workItems.find(id).orElse(null);
        if (workItem == null) {
            return DomainCommandResponse.failResponse("Work item not found: " + id);
        }
        // One delivery at a time per work item: two requests push once.
        changeSets.exclusively(id, () -> {
            deliver(command.runId(), workItem);
            return null;
        });
        return DomainCommandResponse.successResponse(id);
    }

    private void deliver(RunId run, WorkItemView workItem) {
        var id = workItem.id();
        var diagnosis = diagnoses == null ? null : diagnoses.diagnosisOf(id).orElse(null);
        if (diagnosis != null) {
            diagnoses.post(run, workItem, diagnosis);
            return;
        }
        var review = reviews.reviewOf(id).orElse(null);
        if (review != null) {
            // The work item reviews a pull request of others: there is nothing to push.
            reviews.post(run, workItem, review);
            return;
        }
        var existing = changeSets.find(id).orElse(null);
        if (existing != null) {
            switch (existing.status()) {
                case OPEN, EMPTY -> {
                    if (existing.status() == ChangeSetStatus.EMPTY || existing.runId().equals(run)) {
                        // What was recorded may be lost, or the event came twice: say it again.
                        changeSets.update(id, changeSet -> changeSet.republish(run));
                        return;
                    }
                    // Another run changed the branch of an open pull request: it is updated.
                }
                case WITHDRAWN, MERGED, CLOSED -> {
                    return;
                }
                case FAILED -> changeSets.update(id, changeSet -> changeSet.again(run));
                case REQUESTED, REVISING -> {}
            }
        }
        if (workItem.status() == WorkItemStatus.CANCELLED) {
            withdrawn(run, workItem, existing);
            return;
        }
        var target = targets.find(workItem.repository()).orElse(null);
        var results = stageResults.of(id);
        var change = results.changes().filter(c -> !c.patch().isBlank()).orElse(null);
        if (existing != null && existing.number() != null) {
            updatePullRequest(run, workItem, target, existing, change, results.reports());
            return;
        }
        var changeSet = existing != null
                ? existing
                : changeSets.insertIfAbsent(ChangeSet.request(
                        id,
                        run,
                        workItem.repository(),
                        change == null ? null : change.baseCommit(),
                        change == null ? null : change.digest(),
                        clock.instant()));
        try {
            if (target == null) {
                throw new DeliveryRefused(
                        "The repository '" + workItem.repository() + "' is not configured for pull requests.");
            }
            if (change == null) {
                changeSets.update(id, ChangeSet::empty);
                return;
            }
            if (changeSet.digest() == null || !changeSet.digest().equals(change.digest())) {
                throw new DeliveryRefused(
                        "The change found for delivery is not the one that was requested for it: digest "
                                + change.digest() + " instead of " + changeSet.digest() + ".");
            }
            var gates = gateRecords.find(id).orElse(null);
            requireApproved(gates, change);
            publish(workItem, target, changeSet, change, gates, results.reports());
        } catch (DeliveryRefused refused) {
            changeSets.update(id, failing -> failing.failed(refused.getMessage()));
        }
    }

    /**
     * A round after feedback: the change goes on top of the branch of the open pull request, which people may have
     * written to. The pull request that exists is the one that shows it.
     */
    private void updatePullRequest(
            RunId run,
            WorkItemView workItem,
            DeliveryTarget target,
            ChangeSet existing,
            CodeChange change,
            java.util.List<dev.asf.agentexecution.api.StageOutput> reports) {
        var id = workItem.id();
        try {
            if (target == null) {
                throw new DeliveryRefused(
                        "The repository '" + workItem.repository() + "' is not configured for pull requests.");
            }
            if (change == null) {
                throw new DeliveryRefused("The round produced no change to add to the pull request.");
            }
            requireApproved(gateRecords.find(id).orElse(null), change);
            var updating = new AtomicBoolean();
            var now = clock.instant();
            changeSets.update(
                    id, current -> updating.set(current.updating(run, change.baseCommit(), change.digest(), now)));
            if (!updating.get()) {
                // Merged, closed or cancelled in the meantime.
                return;
            }
            var current = changeSets.find(id).orElseThrow();
            var follow = current.follow();
            var head = follow.importedHead() != null ? follow.importedHead() : current.commit();
            // After a conflict, the commit also merges the base branch, so that the pull request merges again.
            var extraParent =
                    follow.importedConflict() && change.baseCommit().equals(follow.importedBase())
                            ? change.baseCommit()
                            : null;
            Credential credential = host.credential(target.github());
            var update = workspace.update(
                    credential,
                    target.github(),
                    current.branch(),
                    change.baseCommit(),
                    change.patch(),
                    head,
                    extraParent,
                    PullRequestDescription.roundMessage(
                            PullRequestDescription.titled(workItem.description(), workItem.issue()), id, run),
                    follow.roundAt());
            changeSets.update(id, updated -> updated.updated(update.head(), update.made(), update.merged()));
        } catch (DeliveryRefused refused) {
            changeSets.update(id, failing -> failing.failed(refused.getMessage()));
        }
    }

    private void publish(
            WorkItemView workItem,
            DeliveryTarget target,
            ChangeSet changeSet,
            CodeChange change,
            GateRecord gates,
            java.util.List<dev.asf.agentexecution.api.StageOutput> reports) {
        var id = workItem.id();
        Credential credential = host.credential(target.github());
        var base = target.base() != null ? target.base() : host.defaultBranch(credential, target.github());
        // Titles and commit messages are plain text: what an issue says must not act from there.
        var titled = PullRequestDescription.titled(workItem.description(), workItem.issue());
        var commit = workspace.push(
                credential,
                target.github(),
                change.baseCommit(),
                change.patch(),
                changeSet.branch(),
                PullRequestDescription.commitMessage(titled, id),
                changeSet.createdAt());
        changeSets.update(id, current -> current.pushed(commit));
        var specifications = stageResults.specifications(id);
        var pullRequest = host.openPullRequest(
                credential,
                target.github(),
                changeSet.branch(),
                base,
                PullRequestDescription.title(titled, id),
                PullRequestDescription.withNotice(
                        PullRequestDescription.body(
                                workItem.description(),
                                specifications.isEmpty() ? null : specifications.getLast(),
                                gates,
                                reports,
                                verifications.latest(id),
                                id,
                                factory,
                                workItems.brief(id).orElse(null),
                                workItem.issue()),
                        mergeNotice(id, changeSet, target)));
        var recorded = new AtomicBoolean();
        changeSets.update(id, current -> recorded.set(current.opened(pullRequest.number(), pullRequest.url())));
        if (!recorded.get()) {
            // Cancelled in between: the pull request that people may have seen for a moment is closed again.
            host.withdraw(credential, target.github(), changeSet.branch(), true);
        }
    }

    /** What cannot be judged is not announced: the look at the pull request judges again before it merges. */
    private String mergeNotice(WorkItemId id, ChangeSet changeSet, DeliveryTarget target) {
        try {
            var decision = merges.decide(id, changeSet.runId(), changeSet.digest());
            return PullRequestDescription.mergeNotice(
                    decision.reasons().stream().map(MergeReason::code).toList(), target.checks());
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Could not tell whether work item {0} may merge: {1}", id,
                    e.getMessage());
            return "";
        }
    }

    /** The decision at the last gate about a change names the change that is delivered. */
    private static void requireApproved(GateRecord gates, CodeChange change) {
        if (gates == null || gates.aboutTheChange().isEmpty()) {
            return;
        }
        var last = gates.aboutTheChange().getLast();
        for (var decision : last.decisions()) {
            if (decision.approved() && !decision.change().equals(change.digest())) {
                throw new DeliveryRefused(
                        "The change found for delivery is not the one that was approved at the gate after '"
                                + last.stage() + "': digest " + change.digest() + " instead of "
                                + decision.change() + ".");
            }
        }
    }

    /** The work item was cancelled before there was anything to push. */
    private void withdrawn(RunId run, WorkItemView workItem, ChangeSet existing) {
        if (existing == null) {
            changeSets.insertIfAbsent(ChangeSet.request(
                    workItem.id(), run, workItem.repository(), null, null, clock.instant()));
        }
        changeSets.update(workItem.id(), ChangeSet::withdraw);
        if (existing != null && existing.status() != ChangeSetStatus.WITHDRAWN && existing.commit() != null) {
            targets.find(workItem.repository()).ifPresent(target -> {
                var credential = host.credential(target.github());
                Withdrawal.withdraw(host, credential, target.github(), existing);
            });
        }
    }
}
