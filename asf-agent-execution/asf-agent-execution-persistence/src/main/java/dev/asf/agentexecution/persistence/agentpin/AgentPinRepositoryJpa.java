package dev.asf.agentexecution.persistence.agentpin;

import dev.asf.agentexecution.core.domain.model.AgentPin;
import dev.asf.agentexecution.core.domain.port.AgentPinRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class AgentPinRepositoryJpa implements AgentPinRepository {

    private final AgentPinRepositoryHelper helper;
    private final AgentPinJPAToAgentPinMapper toDomain;

    AgentPinRepositoryJpa(AgentPinRepositoryHelper helper, AgentPinJPAToAgentPinMapper toDomain) {
        this.helper = helper;
        this.toDomain = toDomain;
    }

    @Override
    public Optional<AgentPin> find(WorkItemId workItemId, String role) {
        return helper.findById(new AgentPinKey(workItemId.value(), role)).map(toDomain);
    }

    @Override
    @Transactional
    public void pin(AgentPin pin, Consumer<AgentPin> action) {
        helper.insertIfAbsent(pin.workItemId().value(), pin.role(), pin.version().toString(), pin.canary());
        action.accept(find(pin.workItemId(), pin.role()).orElseThrow());
    }

    @Override
    @Transactional
    public void markRoundsUsed(WorkItemId workItemId, List<String> roles, Instant at) {
        if (!roles.isEmpty()) {
            helper.markRoundsUsed(workItemId.value(), roles, at);
        }
    }

    @Override
    public List<AgentPin> of(WorkItemId workItemId) {
        return helper.findOfWorkItem(workItemId.value()).stream().map(toDomain).toList();
    }
}
