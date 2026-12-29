package dev.asf.changedelivery.core.application;

import dev.asf.changedelivery.core.domain.model.BuildDiagnosis;
import dev.asf.changedelivery.core.domain.model.DiagnosisState;
import dev.asf.changedelivery.core.domain.port.DiagnosisRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import org.albertsanso.commons.event.Event;

/** The diagnoses in memory: like the database, it hands out copies and keeps only what a change accepted. */
final class InMemoryDiagnoses implements DiagnosisRepository {

    final Map<WorkItemId, BuildDiagnosis> rows = new LinkedHashMap<>();
    final List<Event> published = new ArrayList<>();

    @Override
    public Optional<BuildDiagnosis> find(WorkItemId workItemId) {
        return Optional.ofNullable(rows.get(workItemId)).map(InMemoryDiagnoses::copy);
    }

    @Override
    public Optional<WorkItemId> insertUnlessInProgress(BuildDiagnosis diagnosis) {
        var other = rows.values().stream()
                .filter(d -> !d.state().ended() && d.github().equals(diagnosis.github()))
                .filter(d -> Objects.equals(d.number(), diagnosis.number())
                        && (d.number() != null || d.branch().equals(diagnosis.branch())))
                .map(BuildDiagnosis::workItemId)
                .findFirst();
        if (other.isEmpty()) {
            rows.put(diagnosis.workItemId(), copy(diagnosis));
        }
        return other;
    }

    @Override
    public Optional<WorkItemId> findInProgress(String github, int number) {
        return rows.values().stream()
                .filter(d -> !d.state().ended() && d.github().equals(github) && Objects.equals(d.number(), number))
                .map(BuildDiagnosis::workItemId)
                .findFirst();
    }

    @Override
    public Optional<WorkItemId> findByCommit(String github, String commit) {
        return rows.values().stream()
                .filter(d -> d.github().equals(github) && d.commit().equals(commit))
                .map(BuildDiagnosis::workItemId)
                .findFirst();
    }

    @Override
    public List<WorkItemId> findRepeating() {
        return rows.values().stream()
                .filter(d -> d.state() == DiagnosisState.REPEATING)
                .map(BuildDiagnosis::workItemId)
                .toList();
    }

    @Override
    public boolean update(WorkItemId workItemId, Predicate<BuildDiagnosis> change, Runnable alongside) {
        var found = find(workItemId);
        if (found.isEmpty() || !change.test(found.get())) {
            return false;
        }
        alongside.run();
        rows.put(workItemId, copy(found.get()));
        published.addAll(found.get().getEvents());
        return true;
    }

    private static BuildDiagnosis copy(BuildDiagnosis d) {
        return BuildDiagnosis.createExisting(
                d.workItemId(), d.repository(), d.github(), d.number(), d.url(), d.commit(), d.branch(),
                d.sinceCommit(), d.state(), d.build(), d.commentUrl(), d.reason(), d.createdAt());
    }
}
