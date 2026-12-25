package dev.asf.agentexecution.core.application.findcanarycomparison;

import dev.asf.agentexecution.core.CanaryComparison;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.RoleWork;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.workmanagement.api.WorkOutcomes;
import dev.asf.workmanagement.api.WorkOutcomes.WorkOutcome;
import java.time.Clock;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/**
 * The baseline is the version that was released when the canary started, in the same repositories in the time before:
 * repositories differ more from each other than one of them from one quarter to the next, and while the canary runs its
 * repositories give no new work to the released version.
 */
public class FindCanaryComparisonQueryHandler
        extends DomainQueryHandler<FindCanaryComparisonQuery, CanaryComparison> {

    private final AgentCanaries canaries;
    private final ReleasedVersions releases;
    private final WorkOutcomes outcomes;
    private final Clock clock;

    public FindCanaryComparisonQueryHandler(
            AgentCanaries canaries, ReleasedVersions releases, WorkOutcomes outcomes, Clock clock) {
        this.canaries = canaries;
        this.releases = releases;
        this.outcomes = outcomes;
        this.clock = clock;
    }

    @Override
    public DomainQueryResponse<CanaryComparison> handle(FindCanaryComparisonQuery query) {
        return canaries.find(query.canary())
                .filter(canary -> canary.role().equals(query.role()))
                .map(canary -> DomainQueryResponse.sucessResponse(compare(canary)))
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }

    private CanaryComparison compare(AgentCanary canary) {
        var replaced = replaced(canary);
        var work = canaries.work(canary.id());
        List<RoleWork> before = replaced == null
                ? List.of()
                : canaries.work(
                        canary.role(), replaced, canary.repositories(),
                        canary.startedAt().minus(CanaryComparison.BEFORE), canary.startedAt());
        var ended = outcomes.of(Stream.concat(work.stream(), before.stream()).map(RoleWork::workItemId).toList())
                .stream()
                .collect(Collectors.toMap(WorkOutcome::workItemId, Function.identity()));
        return CanaryComparison.of(canary, replaced, work, before, ended, clock.instant());
    }

    private AgentVersionNumber replaced(AgentCanary canary) {
        return releases.history(canary.role()).stream()
                .filter(release -> !release.releasedAt().isAfter(canary.startedAt()))
                .reduce((_, later) -> later)
                .map(AgentRelease::version)
                .orElse(null);
    }
}
