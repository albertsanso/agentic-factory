package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentRule;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import dev.asf.agentexecution.core.domain.model.ProducedType;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Every role has the agent version asked for, which produces the default report. */
public class FakeAgents implements AgentVersionRepository {

    public ChangePolicy changes = ChangePolicy.COLLECT;

    public int contextTokens;

    /** Null for the default report. */
    public ProducedType produces;

    public List<String> tools = List.of();

    public List<AgentRule> rules = List.of();

    public final List<AgentVersion> published = new ArrayList<>();

    @Override
    public Optional<AgentVersion> find(String role, AgentVersionNumber number) {
        return Optional.of(new AgentVersion(role, number, "claude", "high", "You work.", tools, 500, rules, "hash", produces, changes, contextTokens));
    }

    @Override
    public void add(List<AgentVersion> versions) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<AgentVersion> all() {
        return List.copyOf(published);
    }
}
