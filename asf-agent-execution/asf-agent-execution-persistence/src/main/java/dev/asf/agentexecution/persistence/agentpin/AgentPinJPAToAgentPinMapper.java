package dev.asf.agentexecution.persistence.agentpin;

import dev.asf.agentexecution.core.domain.model.AgentPin;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.platform.kernel.WorkItemId;
import java.util.function.Function;
import org.springframework.stereotype.Component;

@Component
class AgentPinJPAToAgentPinMapper implements Function<AgentPinJPA, AgentPin> {

    @Override
    public AgentPin apply(AgentPinJPA row) {
        return new AgentPin(
                new WorkItemId(row.key.workItemId()),
                row.key.role(),
                AgentVersionNumber.parse(row.version),
                row.canary);
    }
}
