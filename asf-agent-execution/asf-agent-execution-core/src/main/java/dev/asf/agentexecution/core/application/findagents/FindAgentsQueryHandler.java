package dev.asf.agentexecution.core.application.findagents;

import dev.asf.agentexecution.core.AgentRoleStatus;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentVersion;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.quality.api.AgentEvaluations;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindAgentsQueryHandler extends DomainQueryHandler<FindAgentsQuery, List<AgentRoleStatus>> {

    private final AgentVersionRepository versions;
    private final ReleasedVersions releases;
    private final AgentCanaries canaries;
    private final AgentEvaluations evaluations;

    public FindAgentsQueryHandler(
            AgentVersionRepository versions,
            ReleasedVersions releases,
            AgentCanaries canaries,
            AgentEvaluations evaluations) {
        this.evaluations = evaluations;
        this.versions = versions;
        this.releases = releases;
        this.canaries = canaries;
    }

    @Override
    public DomainQueryResponse<List<AgentRoleStatus>> handle(FindAgentsQuery query) {
        var byRole = versions.all().stream()
                .collect(Collectors.groupingBy(AgentVersion::role, TreeMap::new, Collectors.toList()));
        var answer = byRole.entrySet().stream()
                .map(entry -> status(entry.getKey(), entry.getValue()))
                .toList();
        return DomainQueryResponse.sucessResponse(answer);
    }

    private AgentRoleStatus status(String role, List<AgentVersion> published) {
        var history = releases.history(role);
        var released = history.isEmpty() ? null : history.getLast().version().toString();
        var evaluated = history.stream()
                .filter(AgentRelease::evaluated)
                .map(AgentRelease::version)
                .collect(Collectors.toSet());
        return new AgentRoleStatus(
                role,
                released,
                canaries.running(role).map(canary -> canary.version().toString()).orElse(null),
                published.stream()
                        .map(AgentVersion::number)
                        .sorted(Comparator.naturalOrder())
                        .map(number -> new AgentRoleStatus.Version(
                                number.toString(),
                                evaluated.contains(number)
                                        || evaluations.standing(role, number.toString(), null).evaluated()))
                        .toList());
    }
}
