package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.port.AgentVersionRepository;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.quality.api.AgentEvaluations;

/**
 * Which version may get new work, all of it or that of a canary. One that was released before may. Any other must have
 * passed its evaluation against the version in use if its role has a suite; a role without one needs a reason, and the
 * version counts as not evaluated.
 */
public class ReleaseRule {

    private final AgentVersionRepository versions;
    private final ReleasedVersions releases;
    private final AgentEvaluations evaluations;

    public ReleaseRule(AgentVersionRepository versions, ReleasedVersions releases, AgentEvaluations evaluations) {
        this.versions = versions;
        this.releases = releases;
        this.evaluations = evaluations;
    }

    public sealed interface Answer {

        /** {@code inUse} is the release that holds now, and {@code evaluated} whether the version had passed. */
        record Allowed(AgentVersionNumber version, AgentRelease inUse, boolean evaluated) implements Answer {}

        record Refused(String reason) implements Answer {}
    }

    /** {@code reason} is what the person who asks stated, or null. */
    public Answer check(String role, String version, String reason) {
        AgentVersionNumber number;
        try {
            number = AgentVersionNumber.parse(version);
        } catch (IllegalArgumentException e) {
            return new Answer.Refused(e.getMessage());
        }
        var latest = releases.latest(role);
        if (latest.isEmpty() || versions.find(role, number).isEmpty()) {
            return new Answer.Refused("There is no published version %s@%s".formatted(role, number));
        }
        var inUse = latest.get();
        var earlier = releases.history(role).stream()
                .filter(release -> release.version().equals(number))
                .reduce((first, second) -> second);
        if (earlier.isPresent()) {
            return new Answer.Allowed(number, inUse, earlier.get().evaluated());
        }
        var standing = evaluations.standing(role, number.toString(), inUse.version().toString());
        if (standing.hasSuite()) {
            // A reason never replaces a failed or missing evaluation.
            return standing.passed()
                    ? new Answer.Allowed(number, inUse, true)
                    : new Answer.Refused(standing.reason());
        }
        return reason == null
                ? new Answer.Refused("%s@%s was never released and its role has no suite: a reason is needed"
                        .formatted(role, number))
                : new Answer.Allowed(number, inUse, false);
    }
}
