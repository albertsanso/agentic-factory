package dev.asf.governance.core.application.findgatedeciders;

import dev.asf.governance.core.GateReader;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.projectworkflow.api.Projects;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.SortedSet;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Asks the rule of the list of gates once for each person, so that there is no second one. */
public class FindGateDecidersQueryHandler
        extends DomainQueryHandler<FindGateDecidersQuery, Map<String, SortedSet<String>>> {

    private final GateRepository gates;
    private final GateReader reader;
    private final Projects projects;

    public FindGateDecidersQueryHandler(GateRepository gates, GateReader reader, Projects projects) {
        this.gates = gates;
        this.reader = reader;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<Map<String, SortedSet<String>>> handle(FindGateDecidersQuery query) {
        var deciders = new LinkedHashMap<String, SortedSet<String>>();
        gates.find(query.gateId()).ifPresent(gate -> query.users().forEach(user -> reader
                .showDecidable(gate, user, projects.accessOf(user))
                .ifPresent(shown -> deciders.put(user, shown.decidable().roles()))));
        return DomainQueryResponse.sucessResponse(deciders);
    }
}
