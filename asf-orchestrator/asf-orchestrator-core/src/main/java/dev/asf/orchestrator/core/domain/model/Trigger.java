package dev.asf.orchestrator.core.domain.model;

import dev.asf.platform.kernel.RiskTier;
import java.util.List;

/** What happened to a work item since the orchestrator last acted on it. */
public sealed interface Trigger {

    /**
     * The work item was received. With {@code fromBrief} the brief of its campaign is its approved specification, so
     * that a stage which would write one is passed over.
     */
    record Started(boolean fromBrief) implements Trigger {
        public Started() {
            this(false);
        }
    }

    /** A person asked for this stage to run: by a retry, an answer or a resume. */
    record StageRequested(String stage) implements Trigger {}

    /**
     * {@code tier} is that of the change after the stage, and {@code policyRoles} are those that must approve the
     * change at least, whatever the workflow says.
     */
    record StageSucceeded(String stage, RiskTier tier, List<String> policyRoles) implements Trigger {}

    /** The gate after {@code stage} was approved, or a person asked for changes there. */
    record GateDecided(String stage, boolean approved) implements Trigger {}

    record StageFailed(String stage, String reason) implements Trigger {}

    /**
     * The pull request of the work item sent feedback back: {@code text} from the platform. {@code countsAsRound}
     * tells whether it counts as a rework round, and {@code roundsUsed} how many the work item already used.
     */
    record FeedbackReceived(boolean countsAsRound, int roundsUsed, String text) implements Trigger {}

    /**
     * The exit criteria of {@code stage} were checked. {@code tier} and {@code policyRoles} are as for
     * {@link StageSucceeded}, {@code text} the criteria and findings, or why they could not be checked, and
     * {@code roundsUsed} as for {@link DefectsFound}.
     */
    record StageVerified(
            String stage, Verdict verdict, RiskTier tier, List<String> policyRoles, String text, int roundsUsed)
            implements Trigger {}

    /** What the checking of exit criteria came to; {@code BROKEN} if it could not be checked. */
    enum Verdict {
        PASSED,
        FAILED,
        BROKEN
    }

    /** The stage found the work wrong; {@code roundsUsed} counts the returns that the work item already had. */
    record DefectsFound(String stage, String findings, int roundsUsed) implements Trigger {}
}
