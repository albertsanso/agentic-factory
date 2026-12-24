package dev.asf.governance.core.application.finddecidablegates;

import dev.asf.governance.core.GateDetails;
import dev.asf.governance.core.GateReader;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.projectworkflow.api.Projects;
import java.util.List;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindDecidableGatesQueryHandler
        extends DomainQueryHandler<FindDecidableGatesQuery, List<GateDetails>> {

    private final GateRepository gates;
    private final GateReader reader;
    private final Projects projects;

    public FindDecidableGatesQueryHandler(GateRepository gates, GateReader reader, Projects projects) {
        this.gates = gates;
        this.reader = reader;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<List<GateDetails>> handle(FindDecidableGatesQuery query) {
        var access = projects.accessOf(query.user());
        return DomainQueryResponse.sucessResponse(gates.findOpen().stream()
                .map(gate -> reader.showDecidable(gate, query.user(), access))
                .flatMap(Optional::stream)
                .toList());
    }
}
