package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import java.util.List;
import java.util.Optional;

/** Every role has the agent version asked for, which produces the default report. */
public class FakeAgents implements AgentVersionRepository {

    public ChangePolicy changes = ChangePolicy.COLLECT;

    public int contextTokens;

    @Override
    public Optional<AgentVersion> find(String role, AgentVersionNumber number) {
        return Optional.of(new AgentVersion(role, number, "claude", "high", "You work.", List.of(), 500, List.of(), "hash", null, changes, contextTokens));
    }

    @Override
    public void add(List<AgentVersion> versions) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<AgentVersion> all() {
        throw new UnsupportedOperationException();
    }
}
