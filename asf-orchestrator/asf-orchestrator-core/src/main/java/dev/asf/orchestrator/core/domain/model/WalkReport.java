package dev.asf.orchestrator.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import java.util.List;

/** What every way through a workflow comes to. */
public record WalkReport(List<Violation> violations, List<Asked> asked, int mostRuns) {

    public enum Kind {
        /** A change is delivered without a demanded check, or an agent changed it after the check. */
        CHECK,
        /** A change is delivered without a demanded approval, or an agent changed it after the approval. */
        APPROVAL,
        /** A change is delivered without an approved specification. */
        SPECIFICATION,
        /** A state from which nothing leads to a delivery. */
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

    /** Who is asked at a tier after a stage, by the definition and by the demands, each in alphabetical order. */
    public record Asked(RiskTier tier, String stage, List<String> byDefinition, List<String> byDemands) {

        public Asked {
            byDefinition = List.copyOf(byDefinition);
            byDemands = List.copyOf(byDemands);
        }
    }

    public WalkReport {
        violations = List.copyOf(violations);
        asked = List.copyOf(asked);
    }
}
