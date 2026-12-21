package dev.asf.agentexecution.persistence.egressrequest;

import dev.asf.agentexecution.core.domain.model.EgressRequest;
import dev.asf.agentexecution.core.domain.port.EgressRequestRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class EgressRequestRepositoryJpa implements EgressRequestRepository {

    private final EgressRequestRepositoryHelper helper;

    EgressRequestRepositoryJpa(EgressRequestRepositoryHelper helper) {
        this.helper = helper;
    }

    @Override
    @Transactional
    public void insert(List<EgressRequest> requests) {
        for (var request : requests) {
            helper.insert(
                    UUID.randomUUID(),
                    request.runId().value(),
                    request.attempt(),
                    request.sequence(),
                    request.toolCallId(),
                    request.time(),
                    request.host(),
                    request.port(),
                    request.decision(),
                    request.reason());
        }
    }
}
