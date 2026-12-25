package dev.asf.agentexecution.core;

import dev.asf.quality.api.AgentEvaluations;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** What quality answers. Without a suite unless a test sets something. */
public class FakeEvaluations implements AgentEvaluations {

    public Standing standing = new Standing(false, false, false, null);

    /** By version. */
    public final Map<String, Score> scores = new HashMap<>();

    /** The version that {@code standing} was last compared with. */
    public String comparedWith;

    @Override
    public Standing standing(String role, String version, String released) {
        comparedWith = released;
        return standing;
    }

    @Override
    public Score score(String role, String version) {
        return scores.getOrDefault(version, new Score(standing.hasSuite(), 0, 0, null));
    }

    @Override
    public Optional<String> whyNotEvaluated(String role, String version) {
        return standing.hasSuite() ? Optional.empty() : Optional.of("The role %s has no suite".formatted(role));
    }
}
