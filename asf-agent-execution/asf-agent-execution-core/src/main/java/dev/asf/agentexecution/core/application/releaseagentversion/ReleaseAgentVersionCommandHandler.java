package dev.asf.agentexecution.core.application.releaseagentversion;

import dev.asf.agentexecution.core.ReleaseRule;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Releases what {@link ReleaseRule} allows. The release of the version of a running canary ends it. */
public class ReleaseAgentVersionCommandHandler extends DomainCommandHandler<ReleaseAgentVersionCommand> {

    private final ReleaseRule rule;
    private final ReleasedVersions releases;
    private final AgentCanaries canaries;
    private final Clock clock;

    public ReleaseAgentVersionCommandHandler(
            ReleaseRule rule,
            ReleasedVersions releases,
            AgentCanaries canaries,
            Clock clock) {
        this.rule = rule;
        this.releases = releases;
        this.canaries = canaries;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ReleaseAgentVersionCommand command) {
        return switch (rule.check(command.role(), command.version(), command.reason())) {
            case ReleaseRule.Answer.Refused(var reason) -> refuse(reason);
            case ReleaseRule.Answer.ReasonNeeded(var reason) -> refuse(reason);
            case ReleaseRule.Answer.Allowed allowed -> release(command, allowed);
        };
    }

    private DomainCommandResponse release(ReleaseAgentVersionCommand command, ReleaseRule.Answer.Allowed allowed) {
        var release = allowed.inUse()
                .followedBy(
                        allowed.version(), command.actor(), command.reason(), allowed.evaluated(), clock.instant());
        var canary = canaries.running(command.role())
                .filter(running -> running.version().equals(allowed.version()));
        if (canary.isPresent()) {
            var ending = canary.get();
            ending.released(command.actor(), canaries.figures(ending.id()), release.releasedAt());
            return releases.add(release, ending)
                    ? DomainCommandResponse.successResponse(release.sequence())
                    : refuse("The canary of %s@%s ended meanwhile, or another release of the role came first: look at both and ask again"
                            .formatted(command.role(), allowed.version()));
        }
        if (!releases.add(release)) {
            return refuse("Another release of the role %s came first: look at it and ask again"
                    .formatted(command.role()));
        }
        return DomainCommandResponse.successResponse(release.sequence());
    }

    private static DomainCommandResponse refuse(String reason) {
        return DomainCommandResponse.failResponse(reason);
    }
}
