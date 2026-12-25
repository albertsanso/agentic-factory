package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.ReleaseRule.Answer;
import dev.asf.agentexecution.core.domain.model.AgentCanary;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import java.util.Optional;

/**
 * Which version may become a canary: one that {@link ReleaseRule} would let a person release, which is not the released
 * one, while the role has no other canary.
 */
public class CanaryRule {

    private final AgentCanaries canaries;
    private final ReleaseRule releases;

    public CanaryRule(AgentCanaries canaries, ReleaseRule releases) {
        this.canaries = canaries;
        this.releases = releases;
    }

    /** {@code reason} is what the person who asks stated, or null. */
    public Answer check(String role, String version, String reason) {
        var answer = releases.check(role, version, reason);
        if (answer instanceof Answer.Refused) {
            return answer;
        }
        if (answer instanceof Answer.Allowed allowed && allowed.version().equals(allowed.inUse().version())) {
            return new Answer.Refused(released(role, version));
        }
        var running = canaries.running(role);
        return running.isPresent() ? new Answer.Refused(second(role, running)) : answer;
    }

    public static String released(String role, String version) {
        return "%s@%s is the released version: all new work gets it".formatted(role, version);
    }

    /** {@code running} may have ended since. */
    public static String second(String role, Optional<AgentCanary> running) {
        return "The role %s has a running canary already%s".formatted(
                role,
                running.map(canary -> ": %s@%s (%s)".formatted(role, canary.version(), canary.id()))
                        .orElse(""));
    }
}
