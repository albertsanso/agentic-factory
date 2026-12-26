package dev.asf.agentexecution.core.application.findagentdecisions;

import dev.asf.agentexecution.core.AgentDecision;
import dev.asf.agentexecution.core.AgentDecision.Kind;
import dev.asf.agentexecution.core.ToolScope;
import dev.asf.toolgateway.api.ToolServers;
import dev.asf.agentexecution.core.domain.port.ExternalTools;
import dev.asf.agentexecution.core.domain.model.ExternalToolState;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import dev.asf.agentexecution.core.domain.model.VersionApproval;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import java.time.Clock;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindAgentDecisionsQueryHandler
        extends DomainQueryHandler<FindAgentDecisionsQuery, List<AgentDecision>> {

    /** After this a canary that fell back is old news. */
    private static final Duration SHOWN = Duration.ofDays(7);

    private final AgentCanaries canaries;
    private final PublishedVersions versions;
    private final ReleasedVersions releases;
    private final Clock clock;

    private final ExternalTools tools;
    private final ToolServers servers;

    public FindAgentDecisionsQueryHandler(
            AgentCanaries canaries,
            PublishedVersions versions,
            ReleasedVersions releases,
            ExternalTools tools,
            ToolServers servers,
            Clock clock) {
        this.tools = tools;
        this.servers = servers;
        this.canaries = canaries;
        this.versions = versions;
        this.releases = releases;
        this.clock = clock;
    }

    @Override
    public DomainQueryResponse<List<AgentDecision>> handle(FindAgentDecisionsQuery query) {
        var ready = canaries.running().stream()
                .filter(canary -> canary.readyAt() != null)
                .map(canary -> new AgentDecision(
                        Kind.CANARY_READY, canary.role(), canary.version().toString(), canary.readyAt(), canary.id(),
                        canaries.figures(canary.id()).workItems(), null, null, null, null));
        var fellBack = canaries.fellBackSince(clock.instant().minus(SHOWN)).stream()
                .filter(canary -> !followed(canary))
                .map(canary -> new AgentDecision(
                        Kind.CANARY_FELL_BACK, canary.role(), canary.version().toString(), canary.endedAt(), canary.id(),
                        canary.figures().workItems(), canary.exceeded().name(), null, null, null));
        var waiting = versions.all().stream()
                .filter(published -> published.approval() == VersionApproval.WAITING)
                // Not for its publisher, who cannot approve it.
                .filter(published -> published.whyNotApproved(query.user()).isEmpty())
                .map(this::waiting);
        // Only configured tools: of the others nobody can decide anything.
        var external = tools.all().stream()
                .filter(tool -> servers.serverOf(tool.joinedName()).isPresent())
                .filter(tool -> tool.state() == ExternalToolState.WAITING || tool.state() == ExternalToolState.CHANGED)
                .map(tool -> new AgentDecision(
                        tool.state() == ExternalToolState.WAITING ? Kind.TOOL_WAITS : Kind.TOOL_CHANGED,
                        null, null, tool.seenAt(), null, null, null, null, null, tool.joinedName()));
        return DomainQueryResponse.sucessResponse(Stream.of(ready, fellBack, waiting, external)
                .flatMap(found -> found)
                .sorted(Comparator.comparing(AgentDecision::since)
                        .thenComparing(decision -> decision.tool() == null ? decision.role() : decision.tool()))
                .toList());
    }

    /** Whether somebody decided about the role after the canary ended: another canary, or a release. */
    private boolean followed(AgentCanary canary) {
        return canaries.history(canary.role()).stream()
                        .anyMatch(other -> other.startedAt().isAfter(canary.endedAt()))
                || releases.history(canary.role()).stream()
                        .anyMatch(release -> release.releasedAt().isAfter(canary.endedAt()));
    }

    private AgentDecision waiting(PublishedVersion published) {
        var version = published.version();
        return new AgentDecision(
                Kind.VERSION_WAITS, version.role(), version.number().toString(), published.publishedAt(), null, null,
                null, published.publishedBy(),
                ToolScope.additional(version.tools(), published.base(), versions.ofRole(version.role())),
                null);
    }
}
