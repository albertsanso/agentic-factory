package dev.asf.governance.api;

import dev.asf.platform.kernel.RiskTier;
import java.time.Instant;
import java.util.List;

/**
 * The latest risk assessment of a work item, which is null if it has none, and its gates that were decided,
 * oldest first.
 */
public record GateRecord(Assessment assessment, List<DecidedGate> gates) {

    public GateRecord {
        gates = List.copyOf(gates);
    }

    public record Assessment(RiskTier tier, List<Reason> reasons) {

        public Assessment {
            reasons = List.copyOf(reasons);
        }
    }

    public record Reason(String rule, RiskTier tier, List<String> files, String detail) {

        public Reason {
            files = List.copyOf(files);
        }
    }

    /** What was decided about at a gate. */
    public enum Subject {
        CHANGE,
        SPECIFICATION,
        ACTION
    }

    /** {@code openedAt} is since when it waited. */
    public record DecidedGate(
            String stage, Subject subject, RiskTier tier, Instant openedAt, List<Decision> decisions) {

        public DecidedGate {
            decisions = List.copyOf(decisions);
        }
    }

    /** The decided gates about the change, oldest first: those that the delivery of it rests on. */
    public List<DecidedGate> aboutTheChange() {
        return gates.stream().filter(gate -> gate.subject() == Subject.CHANGE).toList();
    }

    /**
     * {@code change} is the digest of the change or specification that was decided; {@code comment} is null for an
     * approval. {@code meaning} is what the signature of a signed approval says, and null without one.
     */
    public record Decision(
            String role,
            String approver,
            boolean approved,
            String comment,
            String change,
            Instant decidedAt,
            String meaning) {

        public Decision(
                String role, String approver, boolean approved, String comment, String change, Instant decidedAt) {
            this(role, approver, approved, comment, change, decidedAt, null);
        }
    }
}
