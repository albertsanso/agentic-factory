package dev.asf.governance.api;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Gates for another context that lets people decide, such as chat. The rules are those of the API, access to the
 * project included.
 */
public interface GateDecisions {

    Optional<Gate> find(UUID gateId);

    /** The gate of the work item that waits for a decision, or empty. */
    default Optional<Gate> openGate(WorkItemId workItemId) {
        throw new UnsupportedOperationException();
    }

    /**
     * Which of {@code users} can decide this gate now, each with the roles for which they can. A user who cannot is
     * not in the answer.
     */
    Map<String, Set<String>> deciders(UUID gateId, Collection<String> users);

    /** {@code change} is the digest that the person was shown. */
    Outcome approve(UUID gateId, String approver, String role, String change);

    Outcome requestChanges(UUID gateId, String approver, String role, String change, String comment);

    /**
     * {@code attention} counts the points of the evidence that need attention. With {@code needsSignature},
     * {@link #approve} is refused: people sign in the portal. {@code action} says what a gate about an action on
     * production would start, in words that people wrote, and is null for other gates.
     */
    record Gate(
            UUID id,
            WorkItemId workItemId,
            String stage,
            Subject subject,
            RiskTier tier,
            String changeDigest,
            Instant openedAt,
            Status status,
            List<Decision> decisions,
            int attention,
            boolean needsSignature,
            String action) {

        public Gate {
            decisions = List.copyOf(decisions);
        }
    }

    enum Subject {
        CHANGE,
        SPECIFICATION,
        ACTION
    }

    enum Status {
        OPEN,
        APPROVED,
        CHANGES_REQUESTED,
        WITHDRAWN
    }

    /** Without the comment, which is the words of a person about the change. */
    record Decision(String role, String approver, boolean approved, Instant decidedAt) {}

    /** {@code refusal} says in words why nothing was recorded, and is null if the decision was. */
    record Outcome(String refusal) {

        public static final Outcome RECORDED = new Outcome(null);

        public boolean recorded() {
            return refusal == null;
        }
    }
}
