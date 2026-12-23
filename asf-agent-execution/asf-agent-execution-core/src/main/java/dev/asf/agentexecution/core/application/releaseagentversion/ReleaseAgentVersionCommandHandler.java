package dev.asf.agentexecution.core.application.releaseagentversion;

import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.quality.api.AgentEvaluations;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * A version that was released before can be released again. Any other must have passed its evaluation against the
 * version in use if its role has a suite; a role without one needs a reason, and the version counts as not evaluated.
 */
public class ReleaseAgentVersionCommandHandler extends DomainCommandHandler<ReleaseAgentVersionCommand> {

    private final AgentVersionRepository versions;
    private final ReleasedVersions releases;
    private final AgentEvaluations evaluations;
    private final Clock clock;

    public ReleaseAgentVersionCommandHandler(
            AgentVersionRepository versions,
            ReleasedVersions releases,
            AgentEvaluations evaluations,
            Clock clock) {
        this.versions = versions;
        this.releases = releases;
        this.evaluations = evaluations;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ReleaseAgentVersionCommand command) {
        AgentVersionNumber number;
        try {
            number = AgentVersionNumber.parse(command.version());
        } catch (IllegalArgumentException e) {
            return refuse(e.getMessage());
        }
        var role = command.role();
        var latest = releases.latest(role);
        if (latest.isEmpty() || versions.find(role, number).isEmpty()) {
            return refuse("There is no published version %s@%s".formatted(role, number));
        }
        var earlier = releases.history(role).stream()
                .filter(release -> release.version().equals(number))
                .reduce((first, second) -> second);
        boolean evaluated;
        if (earlier.isPresent()) {
            evaluated = earlier.get().evaluated();
        } else {
            var standing = evaluations.standing(role, number.toString(), latest.get().version().toString());
            if (standing.hasSuite()) {
                // A reason never replaces a failed or missing evaluation.
                if (!standing.passed()) {
                    return refuse(standing.reason());
                }
                evaluated = true;
            } else if (command.reason() == null) {
                return refuse("%s@%s was never released and its role has no suite: a reason is needed"
                        .formatted(role, number));
            } else {
                evaluated = false;
            }
        }
        var release = latest.get()
                .followedBy(number, command.actor(), command.reason(), evaluated, clock.instant());
        if (!releases.add(release)) {
            return refuse("Another release of the role %s came first: look at it and ask again".formatted(role));
        }
        return DomainCommandResponse.successResponse(release.sequence());
    }

    private static DomainCommandResponse refuse(String reason) {
        return DomainCommandResponse.failResponse(reason);
    }
}
