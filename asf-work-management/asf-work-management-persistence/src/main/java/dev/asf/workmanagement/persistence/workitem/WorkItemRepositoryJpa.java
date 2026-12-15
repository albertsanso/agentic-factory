package dev.asf.workmanagement.persistence.workitem;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import dev.asf.workmanagement.api.DeliveryRequested;
import dev.asf.workmanagement.api.IntentReceived;
import dev.asf.workmanagement.api.StageRequested;
import dev.asf.workmanagement.api.WorkItemCancelled;
import dev.asf.workmanagement.core.domain.event.DeliveryRequestedEvent;
import dev.asf.workmanagement.core.domain.event.IntentReceivedEvent;
import dev.asf.workmanagement.core.domain.event.StageRequestedEvent;
import dev.asf.workmanagement.core.domain.event.WorkItemCancelledEvent;
import dev.asf.workmanagement.core.domain.model.Intent;
import dev.asf.workmanagement.core.domain.model.WorkItem;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import dev.asf.workmanagement.persistence.intent.IntentRepositoryHelper;
import dev.asf.workmanagement.persistence.intent.IntentToIntentJPAMapper;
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
    public Optional<WorkItem> find(WorkItemId id) {
        return workItems.findById(id.value()).map(toDomain);
    }

    @Override
    public Optional<String> findRequester(UUID intentId) {
        return intents.findRequester(intentId);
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

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case IntentReceivedEvent e -> new IntentReceived(e.workItemId());
            case StageRequestedEvent e -> new StageRequested(e.workItemId(), e.stage(), e.runId());
            case DeliveryRequestedEvent e -> new DeliveryRequested(e.workItemId(), e.runId());
            case WorkItemCancelledEvent e -> new WorkItemCancelled(e.workItemId());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
