package dev.asf.governance.core;

import dev.asf.governance.core.domain.model.Decision;
import dev.asf.governance.core.domain.model.GateSubject;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.platform.kernel.RiskTier;
import java.time.Instant;
import java.util.List;

/** What was decided about the change of a work item: its latest assessment, which can be null, and its decided gates. */
public record GateHistory(RiskAssessment assessment, List<DecidedGate> gates) {

    public GateHistory {
        gates = List.copyOf(gates);
    }

    /** A gate with at least one decision. */
    public record DecidedGate(
            String stage, GateSubject subject, RiskTier tier, Instant openedAt, List<Decision> decisions) {

        public DecidedGate {
            decisions = List.copyOf(decisions);
        }
    }
}
