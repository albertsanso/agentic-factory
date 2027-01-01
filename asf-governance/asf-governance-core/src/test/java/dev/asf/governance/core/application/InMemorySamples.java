package dev.asf.governance.core.application;

import dev.asf.governance.core.domain.model.MergeSample;
import dev.asf.governance.core.domain.model.MergeSampleState;
import dev.asf.governance.core.domain.port.MergeSampleRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

public class InMemorySamples implements MergeSampleRepository {

    public final Map<WorkItemId, MergeSample> stored = new LinkedHashMap<>();

    @Override
    public void insertIfAbsent(MergeSample sample) {
        stored.putIfAbsent(sample.workItemId(), sample);
    }

    @Override
    public Optional<MergeSample> find(WorkItemId workItemId) {
        return Optional.ofNullable(stored.get(workItemId));
    }

    @Override
    public List<MergeSample> findAll(Collection<WorkItemId> workItemIds) {
        return workItemIds.stream().flatMap(id -> find(id).stream()).toList();
    }

    @Override
    public List<MergeSample> findWaiting() {
        return stored.values().stream()
                .filter(sample -> sample.state() == MergeSampleState.WAITING)
                .sorted(Comparator.comparing(MergeSample::mergedAt))
                .toList();
    }

    @Override
    public int countWaiting(String project) {
        return (int) findWaiting().stream().filter(sample -> sample.project().equals(project)).count();
    }

    @Override
    public boolean update(WorkItemId workItemId, Consumer<MergeSample> change) {
        var sample = find(workItemId);
        sample.ifPresent(change);
        return sample.isPresent();
    }
}
