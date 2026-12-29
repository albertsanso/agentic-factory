package dev.asf.changedelivery.core.application;

import dev.asf.changedelivery.core.domain.model.BuildFailure;
import dev.asf.changedelivery.core.domain.port.BuildFailureRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import org.albertsanso.commons.event.Event;

/** The failures in memory: like the database, it hands out copies and keeps only what a change accepted. */
final class InMemoryBuildFailures implements BuildFailureRepository {

    final Map<String, BuildFailure> rows = new LinkedHashMap<>();
    final List<Event> published = new ArrayList<>();

    @Override
    public Optional<BuildFailure> find(String github, String commit) {
        return Optional.ofNullable(rows.get(github + "@" + commit)).map(InMemoryBuildFailures::copy);
    }

    @Override
    public synchronized boolean insert(BuildFailure failure) {
        var stored = rows.putIfAbsent(failure.github() + "@" + failure.commit(), copy(failure)) == null;
        if (stored) {
            published.addAll(failure.getEvents());
        }
        return stored;
    }

    @Override
    public synchronized boolean update(String github, String commit, Predicate<BuildFailure> change) {
        var found = find(github, commit);
        if (found.isEmpty() || !change.test(found.get())) {
            return false;
        }
        rows.put(github + "@" + commit, copy(found.get()));
        published.addAll(found.get().getEvents());
        return true;
    }

    @Override
    public List<BuildFailure> latest(String github, int limit) {
        return rows.values().stream()
                .filter(failure -> failure.github().equals(github))
                .sorted(Comparator.comparing(BuildFailure::foundAt).reversed())
                .limit(limit)
                .toList();
    }

    @Override
    public List<BuildFailure> findByCommits(String github, Collection<String> commits) {
        return latest(github, Integer.MAX_VALUE).stream()
                .filter(failure -> commits.contains(failure.commit()))
                .toList();
    }

    @Override
    public int removeFoundBefore(Instant cutoff) {
        var before = rows.size();
        rows.values().removeIf(failure -> failure.foundAt().isBefore(cutoff));
        return before - rows.size();
    }

    private static BuildFailure copy(BuildFailure failure) {
        return BuildFailure.createExisting(
                failure.github(), failure.commit(), failure.checks(), failure.state(), failure.repeated(),
                failure.foundAt(), failure.judgedAt());
    }
}
