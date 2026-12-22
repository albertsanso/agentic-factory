package dev.asf.agentexecution.persistence.agentversion;

import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.ChangePolicy;
import java.util.function.Function;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
class AgentVersionJPAToAgentVersionMapper implements Function<AgentVersionJPA, AgentVersion> {

    private final JsonMapper json;

    AgentVersionJPAToAgentVersionMapper(JsonMapper json) {
        this.json = json;
    }

    @Override
    public AgentVersion apply(AgentVersionJPA row) {
        var settings = json.readValue(row.settings, AgentSettings.class);
        return new AgentVersion(
                row.key.role(),
                AgentVersionNumber.parse(row.key.version()),
                row.model,
                row.effort,
                row.prompt,
                settings.tools(),
                settings.callLimit(),
                settings.rules(),
                row.contentHash,
                settings.produces(),
                ChangePolicy.valueOf(row.changes),
                row.contextTokens);
    }
}
