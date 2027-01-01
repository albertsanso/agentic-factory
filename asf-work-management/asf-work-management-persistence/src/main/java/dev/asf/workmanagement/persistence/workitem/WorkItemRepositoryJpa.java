package dev.asf.workmanagement.persistence.workitem;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import dev.asf.workmanagement.api.CampaignStarted;
import dev.asf.workmanagement.core.domain.event.CampaignStartedEvent;
import dev.asf.workmanagement.api.CampaignStopped;
import dev.asf.workmanagement.core.domain.event.CampaignStoppedEvent;
import dev.asf.workmanagement.api.CampaignResumed;
import dev.asf.workmanagement.core.domain.event.CampaignResumedEvent;
import dev.asf.workmanagement.api.CampaignEnded;
import dev.asf.workmanagement.core.domain.event.CampaignEndedEvent;
import dev.asf.workmanagement.api.CampaignRepositoryLeftOut;
import dev.asf.workmanagement.core.domain.event.CampaignRepositoryLeftOutEvent;
import dev.asf.workmanagement.api.DiagnosisRequested;
import dev.asf.workmanagement.core.domain.event.DiagnosisRequestedEvent;
import dev.asf.workmanagement.api.DeliveryRequested;
import dev.asf.workmanagement.api.IntentReceived;
import dev.asf.workmanagement.api.ReviewRequested;
import dev.asf.workmanagement.api.ReworkRoundStarted;
import dev.asf.workmanagement.api.PlanCreated;
import dev.asf.workmanagement.api.StageRequested;
import dev.asf.workmanagement.api.TasksBlocked;
import dev.asf.workmanagement.api.TasksFinished;
import dev.asf.workmanagement.core.domain.event.PlanCreatedEvent;
import dev.asf.workmanagement.core.domain.event.TasksBlockedEvent;
import dev.asf.workmanagement.core.domain.event.TasksFinishedEvent;
import dev.asf.workmanagement.api.WorkItemActionTaken;
import dev.asf.workmanagement.api.WorkItemBlocked;
import dev.asf.workmanagement.api.WorkItemCancelled;
import dev.asf.workmanagement.api.WorkItemDone;
import dev.asf.workmanagement.core.domain.event.DeliveryRequestedEvent;
import dev.asf.workmanagement.core.domain.event.IntentReceivedEvent;
import dev.asf.workmanagement.core.domain.event.ReviewRequestedEvent;
import dev.asf.workmanagement.core.domain.event.ReworkRoundStartedEvent;
import dev.asf.workmanagement.core.domain.event.StageRequestedEvent;
import dev.asf.workmanagement.core.domain.event.WorkItemActionTakenEvent;
import dev.asf.workmanagement.core.domain.event.WorkItemBlockedEvent;
import dev.asf.workmanagement.core.domain.event.WorkItemCancelledEvent;
import dev.asf.workmanagement.core.domain.event.WorkItemDoneEvent;
import dev.asf.workmanagement.api.RequirementWritten;
import dev.asf.workmanagement.core.domain.event.RequirementWrittenEvent;
import dev.asf.workmanagement.api.RequirementArranged;
import dev.asf.workmanagement.core.domain.event.RequirementArrangedEvent;
import dev.asf.workmanagement.api.RequirementSplit;
import dev.asf.workmanagement.core.domain.event.RequirementSplitEvent;
import dev.asf.workmanagement.api.RequirementStarted;
import dev.asf.workmanagement.core.domain.event.RequirementStartedEvent;
import dev.asf.workmanagement.api.IterationPlanned;
import dev.asf.workmanagement.core.domain.event.IterationPlannedEvent;
import dev.asf.workmanagement.api.ScopeSubmitted;
import dev.asf.workmanagement.core.domain.event.ScopeSubmittedEvent;
import dev.asf.workmanagement.api.ScopeDecided;
import dev.asf.workmanagement.core.domain.event.ScopeDecidedEvent;
import dev.asf.workmanagement.api.IterationStarted;
import dev.asf.workmanagement.core.domain.event.IterationStartedEvent;
import dev.asf.workmanagement.api.IterationEnded;
import dev.asf.workmanagement.core.domain.event.IterationEndedEvent;
import dev.asf.workmanagement.api.IterationClosed;
import dev.asf.workmanagement.core.domain.event.IterationClosedEvent;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.IssueLink;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import dev.asf.workmanagement.persistence.intent.IntentRepositoryHelper;
import dev.asf.workmanagement.persistence.intent.IntentToIntentJPAMapper;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.albertsanso.commons.event.Event;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class WorkItemRepositoryJpa implements WorkItemRepository {

    private final IntentRepositoryHelper intents;
    private final WorkItemRepositoryHelper workItems;
    private final IntentToIntentJPAMapper intentToJpa;
    private final WorkItemToWorkItemJPAMapper toJpa;
    private final WorkItemJPAToWorkItemMapper toDomain;
    private final Outbox outbox;

    WorkItemRepositoryJpa(
            IntentRepositoryHelper intents,
            WorkItemRepositoryHelper workItems,
            IntentToIntentJPAMapper intentToJpa,
            WorkItemToWorkItemJPAMapper toJpa,
            WorkItemJPAToWorkItemMapper toDomain,
            Outbox outbox) {
        this.intents = intents;
        this.workItems = workItems;
        this.intentToJpa = intentToJpa;
        this.toJpa = toJpa;
        this.toDomain = toDomain;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public void create(Intent intent, WorkItem workItem) {
        intents.save(intentToJpa.apply(intent));
        save(workItem);
    }

    @Override
    @Transactional
    public void create(Intent intent, WorkItem workItem, Runnable alongside) {
        create(intent, workItem);
        alongside.run();
    }

    @Override
    public Optional<WorkItem> find(WorkItemId id) {
        return workItems.findById(id.value()).map(toDomain);
    }

    @Override
    public Optional<String> findRequester(UUID intentId) {
        return intents.findRequester(intentId);
    }

    @Override
    public Optional<IssueLink> findIssue(UUID intentId) {
        return intents.findIssue(intentId);
    }

    @Override
    @Transactional
    public boolean update(WorkItemId id, Consumer<WorkItem> change) {
        var workItem = workItems.findByIdForUpdate(id.value()).map(toDomain);
        workItem.ifPresent(change.andThen(this::save));
        return workItem.isPresent();
    }

    private void save(WorkItem workItem) {
        workItems.save(toJpa.apply(workItem));
        workItem.getEvents().stream().map(WorkItemRepositoryJpa::published).forEach(outbox::append);
    }

    private static String name(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    public static DomainEvent published(Event event) {
        return switch (event) {
            case IntentReceivedEvent e -> new IntentReceived(e.workItemId(), e.requester());
            case ReviewRequestedEvent e -> new ReviewRequested(
                    e.workItemId(), e.requester(), e.repository(), e.pullRequest());
            case DiagnosisRequestedEvent e -> new DiagnosisRequested(
                    e.workItemId(), e.requester(), e.repository(), e.pullRequest(), e.commit());
            case WorkItemActionTakenEvent e -> new WorkItemActionTaken(e.workItemId(), e.action().name(), e.actor());
            case StageRequestedEvent e -> new StageRequested(e.workItemId(), e.stage(), e.runId());
            case DeliveryRequestedEvent e -> new DeliveryRequested(e.workItemId(), e.runId());
            case WorkItemCancelledEvent e -> new WorkItemCancelled(
                    e.workItemId(), e.repository(), e.workflow(), e.receivedAt());
            case WorkItemDoneEvent e -> new WorkItemDone(
                    e.workItemId(), e.repository(), e.workflow(), e.receivedAt());
            case WorkItemBlockedEvent e -> new WorkItemBlocked(
                    e.workItemId(), e.repository(), name(e.cause()), e.roundsUsedBy());
            case PlanCreatedEvent e -> new PlanCreated(e.workItemId(), e.runId(), e.tasks());
            case TasksFinishedEvent e -> new TasksFinished(e.workItemId(), e.stage(), e.pass());
            case TasksBlockedEvent e -> new TasksBlocked(e.workItemId(), e.stage(), e.pass(), e.reason());
            case ReworkRoundStartedEvent e -> new ReworkRoundStarted(
                    e.workItemId(), e.repository(), e.workflow(), name(e.cause()));
            case CampaignStartedEvent e -> new CampaignStarted(
                    e.campaign(), e.actor(), e.repositories(), e.briefSha256());
            case CampaignStoppedEvent e -> new CampaignStopped(
                    e.campaign(), e.cause(), e.failed(), e.ended(), e.costUsd(), e.budgetUsd(), e.actor());
            case CampaignResumedEvent e -> new CampaignResumed(e.campaign(), e.actor(), e.excused());
            case CampaignEndedEvent e -> new CampaignEnded(e.campaign(), e.actor(), e.cancelledWork());
            case CampaignRepositoryLeftOutEvent e -> new CampaignRepositoryLeftOut(
                    e.campaign(), e.repository(), e.actor());
            case RequirementWrittenEvent e -> new RequirementWritten(
                    e.project(), e.number(), e.version(), e.actor());
            case RequirementArrangedEvent e -> new RequirementArranged(
                    e.project(), e.number(), e.priorityFrom(), e.priorityTo(), e.ownerFrom(), e.ownerTo(), e.parentFrom(), e.parentTo(), e.actor());
            case RequirementSplitEvent e -> new RequirementSplit(
                    e.project(), e.number(), e.version(), e.slices(), e.actor());
            case RequirementStartedEvent e -> new RequirementStarted(
                    e.project(), e.number(), e.version(), e.actor());
            case IterationPlannedEvent e -> new IterationPlanned(
                    e.project(), e.iteration(), e.actor());
            case ScopeSubmittedEvent e -> new ScopeSubmitted(
                    e.project(), e.iteration(), e.change(), e.digest(), e.actor());
            case ScopeDecidedEvent e -> new ScopeDecided(
                    e.project(), e.iteration(), e.change(), e.approved(), e.role(), e.digest(), e.actor());
            case IterationStartedEvent e -> new IterationStarted(
                    e.project(), e.iteration(), e.requirements(), e.endsAt(), e.actor());
            case IterationEndedEvent e -> new IterationEnded(
                    e.project(), e.iteration(), e.actor());
            case IterationClosedEvent e -> new IterationClosed(
                    e.project(), e.iteration(), e.carriedOver(), e.returned(), e.actor());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
