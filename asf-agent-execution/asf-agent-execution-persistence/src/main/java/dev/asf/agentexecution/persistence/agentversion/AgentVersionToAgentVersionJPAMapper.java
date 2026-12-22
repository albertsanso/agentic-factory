package dev.asf.agentexecution.persistence.agentversion;

import dev.asf.agentexecution.core.domain.model.AgentVersion;
import java.util.function.Function;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
class AgentVersionToAgentVersionJPAMapper implements Function<AgentVersion, AgentVersionJPA> {

    private final JsonMapper json;

    AgentVersionToAgentVersionJPAMapper(JsonMapper json) {
        this.json = json;
    }

    @Override
    public AgentVersionJPA apply(AgentVersion version) {
        var row = new AgentVersionJPA();
        row.key = new AgentVersionKey(version.role(), version.number().toString());
        row.model = version.model();
        row.effort = version.effort();
        row.prompt = version.prompt();
        row.settings = json.writeValueAsString(
                new AgentSettings(version.tools(), version.callLimit(), version.rules(), version.produces()));
        row.contentHash = version.contentHash();
        row.changes = version.changes().name();
        row.contextTokens = version.contextTokens();
        return row;
    }
}
