package dev.asf.operations.core.application.findpendingchecks;

import dev.asf.operations.core.domain.port.DeploymentCheckRepository;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindPendingChecksQueryHandler extends DomainQueryHandler<FindPendingChecksQuery, List<UUID>> {

    private final DeploymentCheckRepository checks;

    public FindPendingChecksQueryHandler(DeploymentCheckRepository checks) {
        this.checks = checks;
    }

    @Override
    public DomainQueryResponse<List<UUID>> handle(FindPendingChecksQuery query) {
        return DomainQueryResponse.sucessResponse(checks.pending());
    }
}
