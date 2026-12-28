package dev.asf.projectworkflow.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import java.util.List;

/** What every way through a definition comes to, computed with the rules by which work moves on. */
public record Walk(List<Violation> violations, List<Asked> asked, int mostRuns) {

    public enum Kind {
        CHECK,
        APPROVAL,
        SPECIFICATION,
        NO_DELIVERY
    }

    /**
     * {@code missing} names the check or role, or is null. {@code changedBy} is the last stage on the way whose agent can
     * change the code, or null, and {@code way} the stages of the shortest way that shows it.
     */
    public record Violation(Kind kind, String missing, String changedBy, List<String> way) {

        public Violation {
            way = List.copyOf(way);
        }
    }

    public record Asked(RiskTier tier, String stage, List<String> byDefinition, List<String> byDemands) {

        public Asked {
            byDefinition = List.copyOf(byDefinition);
            byDemands = List.copyOf(byDemands);
        }
    }

    public Walk {
        violations = List.copyOf(violations);
        asked = List.copyOf(asked);
    }
}
