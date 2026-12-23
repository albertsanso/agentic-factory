package dev.asf.governance.core.application;

import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyActivation;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.PublishedPolicy;
import dev.asf.governance.core.domain.port.PolicyRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.albertsanso.commons.event.Event;

public class InMemoryPolicies implements PolicyRepository {

    public final List<Event> events = new ArrayList<>();
    private final Map<PolicyVersion, PublishedPolicy> versions = new LinkedHashMap<>();
    private final List<PolicyActivation> activations = new ArrayList<>();

    @Override
    public void add(List<Policy> policies, Instant publishedAt) {
        policies.forEach(policy -> versions.put(policy.version(), new PublishedPolicy(policy, publishedAt)));
    }

    @Override
    public Optional<PublishedPolicy> find(PolicyVersion version) {
        return Optional.ofNullable(versions.get(version));
    }

    @Override
    public List<PublishedPolicy> all() {
        return List.copyOf(versions.values());
    }

    @Override
    public List<PolicyActivation> activations() {
        return List.copyOf(activations);
    }

    @Override
    public Optional<PolicyActivation> latestActivation() {
        return activations.isEmpty() ? Optional.empty() : Optional.of(activations.getLast());
    }

    @Override
    public boolean add(PolicyActivation activation) {
        if (activation.sequence() != activations.size() + 1) {
            return false;
        }
        activations.add(activation);
        events.addAll(activation.getEvents());
        return true;
    }
}
