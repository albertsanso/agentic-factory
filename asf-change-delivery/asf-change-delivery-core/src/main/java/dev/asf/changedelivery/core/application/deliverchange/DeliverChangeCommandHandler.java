package dev.asf.changedelivery.core.application.deliverchange;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.PullRequestDescription;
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

    private final ChangeSetRepository changeSets;
    private final DeliveryTargets targets;
    private final WorkItemApi workItems;
    private final StageResults stageResults;
    private final GateRecords gateRecords;
    private final SourceHost host;
    private final Workspace workspace;
    private final Clock clock;
    private final String publicUrl;

    public DeliverChangeCommandHandler(
            ChangeSetRepository changeSets,
            DeliveryTargets targets,
            WorkItemApi workItems,
            StageResults stageResults,
            GateRecords gateRecords,
            SourceHost host,
            Workspace workspace,
            Clock clock,
            String publicUrl) {
        this.changeSets = changeSets;
        this.targets = targets;
        this.workItems = workItems;
        this.stageResults = stageResults;
        this.gateRecords = gateRecords;
        this.host = host;
        this.workspace = workspace;
        this.clock = clock;
        this.publicUrl = publicUrl;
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
        var existing = changeSets.find(id).orElse(null);
        if (existing != null) {
            switch (existing.status()) {
                case OPEN, EMPTY -> {
                    // What was recorded may be lost, or the event came twice: say it again.
                    changeSets.update(id, changeSet -> changeSet.republish(run));
                    return;
                }
                case WITHDRAWN -> {
                    return;
                }
                case FAILED -> changeSets.update(id, changeSet -> changeSet.again(run));
                case REQUESTED -> {}
            }
        }
        if (workItem.status() == WorkItemStatus.CANCELLED) {
            withdrawn(run, workItem, existing);
            return;
        }
        var target = targets.find(workItem.repository()).orElse(null);
        var results = stageResults.of(id);
        var change = results.changes().filter(c -> !c.patch().isBlank()).orElse(null);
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
        var commit = workspace.push(
                credential,
                target.github(),
                change.baseCommit(),
                change.patch(),
                changeSet.branch(),
                PullRequestDescription.commitMessage(workItem.description(), id),
                changeSet.createdAt());
        changeSets.update(id, current -> current.pushed(commit));
        var pullRequest = host.openPullRequest(
                credential,
                target.github(),
                changeSet.branch(),
                base,
                PullRequestDescription.title(workItem.description(), id),
                PullRequestDescription.body(workItem.description(), gates, reports, id, publicUrl));
        var recorded = new AtomicBoolean();
        changeSets.update(id, current -> recorded.set(current.opened(pullRequest.number(), pullRequest.url())));
        if (!recorded.get()) {
            // Cancelled in between: the pull request that people may have seen for a moment is closed again.
            host.withdraw(credential, target.github(), changeSet.branch());
        }
    }

    /** The decision at the last gate names the change that is delivered. */
    private static void requireApproved(GateRecord gates, CodeChange change) {
        if (gates == null || gates.gates().isEmpty()) {
            return;
        }
        var last = gates.gates().getLast();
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
                host.withdraw(credential, target.github(), existing.branch());
            });
        }
    }
}
