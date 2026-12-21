package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.EgressRequest;
import dev.asf.agentexecution.core.domain.port.EgressRequestRepository;
import java.util.ArrayList;
import java.util.List;

/** Keeps what is stored, once for each run, attempt and sequence. */
public class FakeEgressRequests implements EgressRequestRepository {

    public final List<EgressRequest> stored = new ArrayList<>();

    @Override
    public void insert(List<EgressRequest> requests) {
        for (var request : requests) {
            var exists = stored.stream().anyMatch(s -> s.runId().equals(request.runId())
                    && s.attempt() == request.attempt()
                    && s.sequence() == request.sequence());
            if (!exists) {
                stored.add(request);
            }
        }
    }
}
