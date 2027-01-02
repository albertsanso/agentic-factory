package dev.asf.operations.core;

import dev.asf.operations.core.domain.model.Incident;
import dev.asf.operations.core.domain.model.IncidentState;
import dev.asf.operations.core.domain.port.IncidentRepository;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

public class InMemoryIncidents implements IncidentRepository {

    public final Map<UUID, Incident> stored = new LinkedHashMap<>();

    @Override
    public Optional<Incident> findOpen(String repository, String fingerprint) {
        return stored.values().stream()
                .filter(one -> one.repository().equals(repository)
                        && one.fingerprint().equals(fingerprint)
                        && one.state() != IncidentState.CLOSED)
                .findFirst();
    }

    @Override
    public Optional<Incident> find(UUID id) {
        return Optional.ofNullable(stored.get(id));
    }

    @Override
    public Optional<Incident> findByWorkItem(UUID workItemId) {
        return stored.values().stream()
                .filter(one -> workItemId.equals(one.analysis().workItem()))
                .findFirst();
    }

    @Override
    public List<Incident> latest(Collection<String> repositories, int limit) {
        return stored.values().stream()
                .filter(one -> repositories.contains(one.repository()))
                .limit(limit)
                .toList();
    }

    @Override
    public List<Incident> analysing(String repository) {
        return stored.values().stream()
                .filter(one -> one.repository().equals(repository) && one.state() == IncidentState.ANALYSING)
                .toList();
    }

    @Override
    public List<Incident> acting() {
        return stored.values().stream().filter(one -> one.state() == IncidentState.ACTING).toList();
    }

    @Override
    public <T> T exclusively(String repository, Supplier<T> work) {
        return work.get();
    }

    @Override
    public <T> T durably(String repository, Supplier<T> work) {
        return work.get();
    }

    @Override
    public boolean add(Incident incident) {
        return stored.putIfAbsent(incident.id(), incident) == null;
    }

    @Override
    public boolean update(Incident incident) {
        return true;
    }
}
