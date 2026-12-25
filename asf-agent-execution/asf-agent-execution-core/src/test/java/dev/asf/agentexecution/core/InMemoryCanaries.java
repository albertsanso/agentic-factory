package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.CanaryFigures;
import dev.asf.agentexecution.core.domain.model.CanaryStatus;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import java.util.ArrayList;
import java.util.List;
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
}
