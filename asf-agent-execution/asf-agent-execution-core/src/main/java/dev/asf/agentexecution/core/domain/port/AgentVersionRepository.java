package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import java.util.List;
import java.util.Optional;

/** The published versions. They are only ever added. */
public interface AgentVersionRepository {

    Optional<AgentVersion> find(String role, AgentVersionNumber number);

    void add(List<AgentVersion> versions);

    /** Every published version. */
    List<AgentVersion> all();
}
