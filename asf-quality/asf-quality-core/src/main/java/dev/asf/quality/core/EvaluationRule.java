package dev.asf.quality.core;

import dev.asf.agentexecution.api.AgentReleases;
import java.util.Optional;

/** Which versions can be evaluated: those that runs may use, of a role that has a suite. */
public class EvaluationRule {

    private final AgentReleases releases;
    private final SuiteCatalogue suites;

    public EvaluationRule(AgentReleases releases, SuiteCatalogue suites) {
        this.releases = releases;
        this.suites = suites;
    }

    /** Why not, or empty. */
    public Optional<String> refusal(String role, String version) {
        return releases.whyNotUsable(role, version)
                .or(() -> suites.current(role).isEmpty()
                        ? Optional.of("The role %s has no suite".formatted(role))
                        : Optional.empty());
    }
}
