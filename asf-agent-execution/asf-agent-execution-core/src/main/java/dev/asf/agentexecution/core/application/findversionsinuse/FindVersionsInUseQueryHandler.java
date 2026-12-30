package dev.asf.agentexecution.core.application.findversionsinuse;

import dev.asf.agentexecution.core.ArtifactNames;
import dev.asf.agentexecution.core.VersionInUse;
import dev.asf.agentexecution.core.VersionInUse.WorkCost;
import dev.asf.agentexecution.core.VersionScores;
import dev.asf.agentexecution.core.VersionSettings;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindVersionsInUseQueryHandler extends DomainQueryHandler<FindVersionsInUseQuery, List<VersionInUse>> {

    /** How far back the runs go whose cost is shown. */
    private static final int DAYS = 30;

    private final PublishedVersions versions;
    private final ReleasedVersions releases;
    private final AgentCanaries canaries;
    private final VersionScores scores;
    private final Clock clock;

    public FindVersionsInUseQueryHandler(
            PublishedVersions versions,
            ReleasedVersions releases,
            AgentCanaries canaries,
            VersionScores scores,
            Clock clock) {
        this.versions = versions;
        this.releases = releases;
        this.canaries = canaries;
        this.scores = scores;
        this.clock = clock;
    }

    @Override
    public DomainQueryResponse<List<VersionInUse>> handle(FindVersionsInUseQuery query) {
        var inUse = new ArrayList<VersionInUse>();
        var roles = versions.all().stream().map(published -> published.version().role()).distinct().toList();
        for (var role : roles) {
            releases.latest(role).ifPresent(release -> inUse.add(
                    describe(role, release.version(), "RELEASED", List.of())));
            canaries.running(role).ifPresent(canary -> inUse.add(canary(canary)));
        }
        return DomainQueryResponse.sucessResponse(List.copyOf(inUse));
    }

    private VersionInUse canary(AgentCanary canary) {
        return describe(canary.role(), canary.version(), "CANARY", canary.repositories());
    }

    private VersionInUse describe(
            String role, AgentVersionNumber number, String state, List<String> repositories) {
        var published = versions.find(role, number).orElseThrow();
        var settings = VersionSettings.of(published);
        return new VersionInUse(
                role, settings.version(), state, repositories, settings.model(), settings.effort(), settings.tools(),
                settings.keepsChanges(), settings.base(), scores.of(role, settings.version()), cost(published));
    }

    private WorkCost cost(PublishedVersion published) {
        var version = published.version();
        // The Iteration Planner and the Release Writer: what they work on is no work item, and so has no pin.
        if (version.produces().type().equals(ArtifactNames.SCOPE_PROPOSAL)
                || version.produces().type().equals(ArtifactNames.RELEASE_NOTES)) {
            return new WorkCost(DAYS, 0, null, true, "NO_WORK_ITEMS");
        }
        var cost = canaries.cost(version.role(), version.number(), clock.instant().minus(Duration.ofDays(DAYS)));
        return new WorkCost(
                DAYS, cost.workItems(), cost.averageUsd(), cost.complete(), cost.workItems() == 0 ? "NO_WORK" : null);
    }
}
