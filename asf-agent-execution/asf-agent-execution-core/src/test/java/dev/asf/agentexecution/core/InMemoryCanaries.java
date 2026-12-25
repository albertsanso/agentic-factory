package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.CanaryFigures;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.CanaryStatus;
import dev.asf.agentexecution.core.domain.model.RoleWork;
import dev.asf.agentexecution.core.domain.model.VersionCost;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The canaries, in memory, with the refusal of a second one that runs for a role. */
public class InMemoryCanaries implements AgentCanaries {

    public final List<AgentCanary> canaries = new ArrayList<>();

    /** What every canary came to. */
    public CanaryFigures figures = CanaryFigures.NONE;

    @Override
    public Optional<AgentCanary> running(String role) {
        return running().stream().filter(canary -> canary.role().equals(role)).findFirst();
    }

    @Override
    public List<AgentCanary> running() {
        return canaries.stream().filter(canary -> canary.status() == CanaryStatus.RUNNING).toList();
    }

    @Override
    public Optional<AgentCanary> find(UUID id) {
        return canaries.stream().filter(canary -> canary.id().equals(id)).findFirst();
    }

    @Override
    public List<AgentCanary> history(String role) {
        return canaries.reversed().stream().filter(canary -> canary.role().equals(role)).toList();
    }

    @Override
    public boolean add(AgentCanary canary) {
        return running(canary.role()).isEmpty() && canaries.add(canary);
    }

    /** The canary that was read is the stored one, so it has ended here already. */
    @Override
    public boolean end(AgentCanary canary) {
        return true;
    }

    @Override
    public CanaryFigures figures(UUID id) {
        return figures;
    }

    /** Those that were noted as ready, with when. */
    public final Map<UUID, Instant> ready = new HashMap<>();

    @Override
    public void ready(UUID id, Instant at) {
        ready.putIfAbsent(id, at);
    }

    @Override
    public List<AgentCanary> fellBackSince(Instant from) {
        return canaries.stream()
                .filter(canary -> canary.status() == CanaryStatus.FELL_BACK && !canary.endedAt().isBefore(from))
                .toList();
    }

    /** What the runs of every version cost. */
    public VersionCost cost = new VersionCost(0, BigDecimal.ZERO, true);

    /** From when on they were asked for. */
    public Instant costFrom;

    @Override
    public VersionCost cost(String role, AgentVersionNumber version, Instant from) {
        costFrom = from;
        return cost;
    }

    @Override
    public List<RoleWork> work(UUID canary) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<RoleWork> work(
            String role, AgentVersionNumber version, List<String> repositories, Instant from, Instant until) {
        throw new UnsupportedOperationException();
    }
}
