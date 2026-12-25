package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.AgentRelease;
import dev.asf.agentexecution.core.domain.model.AgentVersionNumber;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.quality.api.AgentEvaluations;

/**
 * Which version may get new work, all of it or that of a canary. One that was released before may. Any other must have
 * passed its evaluation against the version in use if its role has a suite; a role without one needs a reason, and the
 * version counts as not evaluated. One that waits for a second person, or was declined, may not.
 */
public class ReleaseRule {

    private final PublishedVersions versions;
    private final ReleasedVersions releases;
    private final AgentEvaluations evaluations;

    public ReleaseRule(PublishedVersions versions, ReleasedVersions releases, AgentEvaluations evaluations) {
        this.versions = versions;
        this.releases = releases;
        this.evaluations = evaluations;
    }

    public sealed interface Answer {

        /** {@code inUse} is the release that holds now, and {@code evaluated} whether the version had passed. */
        record Allowed(AgentVersionNumber version, AgentRelease inUse, boolean evaluated) implements Answer {}

        /** It may not, whatever the person states. */
        record Refused(String reason) implements Answer {}

        /** It may once the person states a reason. */
        record ReasonNeeded(String reason) implements Answer {}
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
        var published = versions.find(role, number);
        if (latest.isEmpty() || published.isEmpty()) {
            return new Answer.Refused("There is no published version %s@%s".formatted(role, number));
        }
        var unusable = published.get().whyNotUsable();
        if (unusable.isPresent()) {
            return new Answer.Refused(unusable.get());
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
                ? new Answer.ReasonNeeded("%s@%s was never released and its role has no suite: a reason is needed"
                        .formatted(role, number))
                : new Answer.Allowed(number, inUse, false);
    }
}
