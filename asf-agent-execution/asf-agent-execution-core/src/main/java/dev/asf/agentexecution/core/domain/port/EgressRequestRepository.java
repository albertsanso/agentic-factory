package dev.asf.agentexecution.core.domain.port;

import dev.asf.agentexecution.core.domain.model.EgressRequest;
import java.util.List;

public interface EgressRequestRepository {

    /** Stores a request that is not stored yet, by run, attempt and sequence; the others are ignored. */
    void insert(List<EgressRequest> requests);

    /** Stores nothing, for callers that have no use for it. */
    EgressRequestRepository NONE = requests -> {};
}
