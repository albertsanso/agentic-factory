package dev.asf.agentexecution.persistence.agentversion;

import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class AgentVersionRepositoryJpa implements AgentVersionRepository {

    private final AgentVersionRepositoryHelper helper;
    private final AgentVersionJPAToAgentVersionMapper toDomain;
    private final AgentVersionToAgentVersionJPAMapper toJpa;

    AgentVersionRepositoryJpa(
            AgentVersionRepositoryHelper helper,
            AgentVersionJPAToAgentVersionMapper toDomain,
            AgentVersionToAgentVersionJPAMapper toJpa) {
        this.helper = helper;
        this.toDomain = toDomain;
        this.toJpa = toJpa;
    }

    @Override
    public Optional<AgentVersion> find(String role, AgentVersionNumber number) {
        return helper.findById(new AgentVersionKey(role, number.toString())).map(toDomain);
    }

    @Override
    @Transactional
    public void add(List<AgentVersion> versions) {
        helper.saveAll(versions.stream().map(toJpa).toList());
    }

    @Override
    public List<AgentVersion> all() {
        return helper.findAll().stream().map(toDomain).toList();
    }
}
