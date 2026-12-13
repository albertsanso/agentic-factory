package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.IntentReceived;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemView;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

public class WorkItemService implements WorkItemApi {

    private final WorkItemRepository repository;
    private final Clock clock;

    public WorkItemService(WorkItemRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    public WorkItemId submitIntent(String channel, String requester, String repository, String text) {
        var intent = new Intent(UUID.randomUUID(), channel, requester, repository, text, clock.instant());
        var workItem = WorkItem.from(intent);
        this.repository.create(intent, workItem, new IntentReceived(workItem.id()));
        return workItem.id();
    }

    @Override
    public Optional<WorkItemView> find(WorkItemId id) {
        return repository
                .find(id)
                .map(w -> new WorkItemView(
                        w.id(), w.repository(), w.description(), w.status(), w.stage(), w.blockedReason()));
    }

    @Override
    public void enterStage(WorkItemId id, String stage) {
        repository.update(id, w -> w.enterStage(stage));
    }

    @Override
    public void complete(WorkItemId id) {
        repository.update(id, WorkItem::complete);
    }

    @Override
    public void block(WorkItemId id, String reason) {
        repository.update(id, w -> w.block(reason));
    }
}
