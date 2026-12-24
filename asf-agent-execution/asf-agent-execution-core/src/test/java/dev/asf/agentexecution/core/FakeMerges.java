package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.TaskMerge;
import dev.asf.agentexecution.core.domain.model.TaskMergeStatus;
import dev.asf.agentexecution.core.domain.port.TaskMergeRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.albertsanso.commons.event.Event;

/** Merges in memory. Keeps the names of the events that were recorded. */
public class FakeMerges implements TaskMergeRepository {

    public final Map<UUID, TaskMerge> stored = new LinkedHashMap<>();
    public final List<String> events = new ArrayList<>();

    @Override
    public void insertIfAbsent(TaskMerge merge) {
        stored.putIfAbsent(merge.id(), merge);
    }

    @Override
    public Optional<TaskMerge> find(UUID id) {
        return Optional.ofNullable(stored.get(id));
    }

    @Override
    public Optional<TaskMerge> updateNextDue(Instant now, Consumer<TaskMerge> change) {
        var next = stored.values().stream()
                .filter(merge -> merge.status() == TaskMergeStatus.PENDING && !merge.dueAt().isAfter(now))
                .findFirst();
        next.ifPresent(change.andThen(this::save));
        // As a row read from the table: what others change afterwards does not show in it.
        return next.map(FakeMerges::copy);
    }

    @Override
    public boolean update(UUID id, Predicate<TaskMerge> change) {
        var merge = stored.get(id);
        if (merge == null || !change.test(merge)) {
            return false;
        }
        save(merge);
        return true;
    }

    @Override
    public void updatePending(WorkItemId workItemId, Consumer<TaskMerge> change) {
        stored.values().stream()
                .filter(merge -> merge.workItemId().equals(workItemId) && merge.status() == TaskMergeStatus.PENDING)
                .toList()
                .forEach(change.andThen(this::save));
    }

    private void save(TaskMerge merge) {
        for (Event event : merge.getEvents()) {
            events.add(event.getClass().getSimpleName());
        }
        stored.put(merge.id(), copy(merge));
    }

    private static TaskMerge copy(TaskMerge m) {
        return TaskMerge.createExisting(
                m.id(), m.workItemId(), m.stage(), m.task(), m.runId(), m.repository(), m.status(), m.attempt(),
                m.dueAt(), m.ours(), m.files());
    }
}
